package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.NewPost;
import vt.voyager.community_service.application.dto.PostChange;
import vt.voyager.community_service.application.dto.PostEdit;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.dto.PostWrite;
import vt.voyager.community_service.application.port.inbound.PostWritePort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.aggregate.PostQuota;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostText;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Đăng, sửa, xoá bài. */
@RequiredArgsConstructor
public class PostWriteUseCase implements PostWritePort {
  private final PostRepository posts;
  private final PostQuotaRepository quotas;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final PostRemovalUseCase removal;
  private final PostTagsUseCase tags;
  private final PostShareUseCase shares;
  private final Clock clock;

  @Override
  public PostWrite prepareCreate(UUID me, boolean moderator, NewPost request) {
    if (request.clientPostId() == null) {
      throw new InvalidFieldException("clientPostId");
    }
    var author = new UserId(me);
    // Gửi lại: trả bài đã lưu trước khi kiểm bất cứ gì khác, kể cả lượt đăng (EC-001).
    var stored = posts.findByClient(author, request.clientPostId());
    if (stored.isPresent()) {
      return new PostWrite(access.viewer(author, moderator), stored.get(), true);
    }
    shares.refuseFiles(request.sharedPostId(), request.attachmentIds());
    refuseFiles(request.attachmentIds());
    // Hỏi Circle trước khi ghi: user-service hỏng thì 503 mà chưa lưu gì.
    var viewer = access.viewer(author, moderator);
    var marked = tags.prepare(viewer, List.of(), request.text(), request.mentions());
    var text = marked.body(PostText.bodyOf(marked.counted(), request.sharedPostId() != null));
    var visibility = PostVisibility.of(request.visibility());
    var draft =
        request.sharedPostId() == null
            ? Post.published(request.clientPostId(), author, text, visibility, clock.instant())
            : Post.sharing(
                request.clientPostId(),
                author,
                text,
                visibility,
                shares.originalOf(viewer, request.sharedPostId()),
                clock.instant());
    return new PostWrite(viewer, draft, false, marked);
  }

  @Override
  public PostWrite create(PostWrite write) {
    var draft = write.post();
    var author = draft.authorId();
    // Gửi song song: cùng mã thành hai bài, hay cùng thấy còn lượt thứ 50 (write skew). Khoá theo
    // người đăng rồi mới đọc; unique (author_id, client_post_id) là lớp chặn cuối.
    var quota = quotas.lock(author);
    var stored = posts.findByClient(author, draft.clientPostId());
    if (stored.isPresent()) {
      return new PostWrite(write.viewer(), stored.get(), true);
    }
    quota.take(clock.instant());
    shares.count(write.viewer(), draft);
    posts.add(draft);
    posts.saveMarks(draft, write.marked().mentions());
    tags.announce(write.viewer(), draft, write.marked().added());
    quotas.save(quota);
    return write;
  }

  @Override
  public PostEdit prepareEdit(UUID me, boolean moderator, UUID postId, PostChange change) {
    var viewer = access.viewer(new UserId(me), moderator);
    var post = authored(viewer, postId);
    if (change.version() == null) {
      throw new InvalidFieldException("version");
    }
    shares.refuseFiles(post.sharedPostId(), change.attachmentIds());
    refuseFiles(change.attachmentIds());
    var marked =
        tags.prepare(viewer, posts.mentionsOf(post.id()), change.text(), change.mentions());
    return new PostEdit(
        viewer,
        postId,
        marked.body(PostText.bodyOf(marked.counted(), post.sharedPostId() != null)),
        PostVisibility.of(change.visibility()),
        marked);
  }

  @Override
  public PostWrite edit(PostEdit edit, long seenVersion) {
    // Hai thiết bị cùng sửa (lost update): khoá dòng rồi mới so version client đã đọc.
    var post = posts.lock(new PostId(edit.postId())).orElseThrow(PostUnavailableException::new);
    post.edit(seenVersion, edit.text(), edit.visibility(), clock.instant());
    posts.save(post);
    posts.saveMarks(post, edit.marked().mentions());
    tags.announce(edit.viewer(), post, edit.marked().added());
    return new PostWrite(edit.viewer(), post, false);
  }

  @Override
  public void authorizeDelete(UUID me, boolean moderator, UUID postId) {
    authored(access.viewer(new UserId(me), moderator), postId);
  }

  @Override
  public void delete(UUID postId) {
    // Hai lần xoá cùng lúc, hay xoá lúc đang sửa: ai tới sau không còn thấy dòng và nhận 404.
    removal.remove(posts.lock(new PostId(postId)).orElseThrow(PostUnavailableException::new));
  }

  @Override
  public PostView view(PostWrite write) {
    return views.of(write.viewer(), List.of(write.post())).stream()
        .findFirst()
        .orElseThrow(PostUnavailableException::new);
  }

  @Override
  public void removeOldSends() {
    quotas.removeOld(clock.instant().minus(PostQuota.WINDOW));
  }

  /** 404 trước 403: không tương tác được với bài thì như bài không tồn tại. */
  private Post authored(Viewer viewer, UUID postId) {
    var post = access.requireFull(viewer, postId);
    post.requireAuthor(viewer.user());
    return post;
  }

  // Hai loại dưới đây story sau thay bằng phần làm thật; danh sách rỗng là không có.

  private static void refuseFiles(List<UUID> attachmentIds) {
    if (attachmentIds != null && !attachmentIds.isEmpty()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }
}
