package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.MentionInput;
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
import vt.voyager.community_service.application.dto.FileChange;

/** Đăng, sửa, xoá bài. */
@RequiredArgsConstructor
public class PostWriteUseCase implements PostWritePort {
  private final PostRepository posts;
  private final PostQuotaRepository quotas;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final PostRemovalUseCase removal;
  private final PostFilesUseCase files;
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
      return stored(access.viewer(author, moderator), stored.get());
    }
    refuseShare(request.sharedPostId());
    refuseMentions(request.mentions());
    var change = files.prepare(author, request.attachmentIds());
    var draft =
        Post.published(
            request.clientPostId(),
            author,
            PostText.bodyOf(request.text(), !change.ids().isEmpty()),
            PostVisibility.of(request.visibility()),
            clock.instant());
    // Hỏi Circle trước khi ghi: user-service hỏng thì 503 mà chưa lưu gì.
    return new PostWrite(access.viewer(author, moderator), draft, false, change);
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
      return stored(write.viewer(), stored.get());
    }
    quota.take(clock.instant());
    var videos = files.lockVideo(author, write.files());
    posts.add(draft);
    if (!write.files().ids().isEmpty()) {
      // Mọi file vừa gắn đều đang xử lý nên bài mới chưa thể hỏng.
      files.save(draft, write.files(), videos);
    }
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
    refuseMentions(change.mentions());
    var wanted = files.prepare(viewer.user(), change.attachmentIds());
    return new PostEdit(
        viewer,
        postId,
        PostText.bodyOf(change.text(), post.sharedPostId() != null || !wanted.ids().isEmpty()),
        PostVisibility.of(change.visibility()),
        wanted);
  }

  @Override
  public PostWrite edit(PostEdit edit, long seenVersion) {
    // Hai thiết bị cùng sửa (lost update): khoá dòng rồi mới so version client đã đọc.
    // Khoá người (video mới) trước, dòng bài sau, các dòng file cuối cùng.
    var videos = files.lockVideo(edit.viewer().user(), edit.files());
    var post = posts.lock(new PostId(edit.postId())).orElseThrow(PostUnavailableException::new);
    post.requireVersion(seenVersion);
    var saved = files.save(post, edit.files(), videos);
    post.edit(seenVersion, edit.text(), edit.visibility(), saved.changed(), clock.instant());
    post.refreshBroken(saved.statuses());
    posts.save(post);
    return new PostWrite(edit.viewer(), post, false, edit.files());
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

  // Ba loại dưới đây story sau thay bằng phần làm thật; danh sách rỗng là không có.

  private static PostWrite stored(Viewer viewer, Post post) {
    return new PostWrite(viewer, post, true, new FileChange(List.of(), false));
  }

  private static void refuseShare(UUID sharedPostId) {
    if (sharedPostId != null) {
      throw new InvalidFieldException("sharedPostId");
    }
  }

  private static void refuseMentions(List<MentionInput> mentions) {
    if (mentions != null && !mentions.isEmpty()) {
      throw new InvalidFieldException("mentions");
    }
  }
}
