package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.dto.NewPost;
import vt.voyager.community_service.application.dto.PostChange;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.dto.PostWrite;
import vt.voyager.community_service.application.port.inbound.PostWritePort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.PostLimitException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostLimit;
import vt.voyager.community_service.domain.value.PostText;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Đăng, sửa, xoá bài. */
@RequiredArgsConstructor
public class PostWriteUseCase implements PostWritePort {
  private final PostRepository posts;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final PostRemovalUseCase removal;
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
    refuseMentions(request.mentions());
    var draft =
        Post.published(
            request.clientPostId(),
            author,
            PostText.bodyOf(request.text(), request.sharedPostId() != null),
            PostVisibility.of(request.visibility()),
            clock.instant());
    // Hỏi Circle trước khi ghi: user-service hỏng thì 503 mà chưa lưu gì.
    var viewer = access.viewer(author, moderator);
    return new PostWrite(viewer, shares.prepare(viewer, draft, request.sharedPostId()), false);
  }

  @Override
  public PostWrite create(PostWrite write) {
    var draft = write.post();
    var author = draft.authorId();
    // Gửi song song: cùng mã thành hai bài, hay cùng thấy còn lượt thứ 50 (write skew). Khoá theo
    // người đăng rồi mới đọc; unique (author_id, client_post_id) là lớp chặn cuối.
    posts.lockAuthor(author);
    var stored = posts.findByClient(author, draft.clientPostId());
    if (stored.isPresent()) {
      return new PostWrite(write.viewer(), stored.get(), true);
    }
    var now = clock.instant();
    PostLimit.retryAt(posts.sendsSince(author, now.minus(PostLimit.WINDOW)), now)
        .ifPresent(
            retryAt -> {
              throw new PostLimitException(retryAt);
            });
    shares.count(write.viewer(), draft);
    posts.add(draft);
    posts.addSend(author, now);
    return write;
  }

  @Override
  public PostWrite prepareEdit(UUID me, boolean moderator, UUID postId, PostChange change) {
    var viewer = access.viewer(new UserId(me), moderator);
    var post = authored(viewer, postId);
    if (change.version() == null) {
      throw new InvalidFieldException("version");
    }
    shares.refuseFiles(post.sharedPostId(), change.attachmentIds());
    refuseFiles(change.attachmentIds());
    refuseMentions(change.mentions());
    var proposal =
        post.edited(
            post.version(),
            PostText.bodyOf(change.text(), post.sharedPostId() != null),
            PostVisibility.of(change.visibility()),
            clock.instant());
    return new PostWrite(viewer, proposal, false);
  }

  @Override
  public PostWrite edit(PostWrite write, long seenVersion) {
    var proposal = write.post();
    // Hai thiết bị cùng sửa (lost update): khoá dòng rồi mới so version client đã đọc.
    var locked = posts.lock(proposal.id()).orElseThrow(PostUnavailableException::new);
    var edited =
        locked.edited(seenVersion, proposal.text(), proposal.visibility(), clock.instant());
    posts.update(edited);
    return new PostWrite(write.viewer(), edited, false);
  }

  @Override
  public void authorizeDelete(UUID me, boolean moderator, UUID postId) {
    authored(access.viewer(new UserId(me), moderator), postId);
  }

  @Override
  public void delete(UUID postId) {
    // Hai lần xoá cùng lúc, hay xoá lúc đang sửa: ai tới sau không còn thấy dòng và nhận 404.
    removal.remove(posts.lock(postId).orElseThrow(PostUnavailableException::new));
  }

  @Override
  public PostView view(PostWrite write) {
    return views.of(write.viewer(), List.of(write.post())).getFirst();
  }

  @Override
  public void removeOldSends() {
    posts.removeSendsBefore(clock.instant().minus(PostLimit.WINDOW));
  }

  /** 404 trước 403: không tương tác được với bài thì như bài không tồn tại. */
  private Post authored(Viewer viewer, UUID postId) {
    var post = access.requireFull(viewer, postId);
    post.requireAuthor(viewer.id());
    return post;
  }

  // Hai loại dưới đây story sau thay bằng phần làm thật; danh sách rỗng là không có.

  private static void refuseFiles(List<UUID> attachmentIds) {
    if (attachmentIds != null && !attachmentIds.isEmpty()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }

  private static void refuseMentions(List<MentionInput> mentions) {
    if (mentions != null && !mentions.isEmpty()) {
      throw new InvalidFieldException("mentions");
    }
  }
}
