package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.CommentModeration;
import vt.voyager.community_service.application.port.inbound.ModerationPort;
import vt.voyager.community_service.domain.aggregate.ContentRemoval;
import vt.voyager.community_service.domain.event.ContentRemoved;
import vt.voyager.community_service.domain.exception.CommentUnavailableException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.ContentRemovalRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.Access;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.ContentKind;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Kiểm duyệt viên gỡ nội dung: xoá như người đăng xoá, thêm một bản ghi và một lời báo (ADR-005). */
@RequiredArgsConstructor
public class ModerationUseCase implements ModerationPort {
  private final PostAccessUseCase access;
  private final PostRepository posts;
  private final PostRemovalUseCase removal;
  private final CommentAccessUseCase commentAccess;
  private final CommentRepository comments;
  private final CommentRemovalUseCase commentRemoval;
  private final ContentRemovalRepository removals;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public Viewer authorizePost(UUID moderator, UUID postId) {
    var viewer = access.viewer(new UserId(moderator), true);
    access.requireReadable(viewer, postId);
    return viewer;
  }

  @Override
  public void removePost(Viewer moderator, UUID postId) {
    // Hai người cùng gỡ, hay gỡ lúc người đăng xoá: khoá dòng, ai tới sau không còn thấy bài nên
    // không ghi gì. Xét quyền lại trên dòng đã khoá vì mức xem có thể vừa đổi.
    var post =
        posts
            .lock(new PostId(postId))
            .filter(it -> moderator.access(it, true, true) != Access.NONE)
            .orElseThrow(PostUnavailableException::new);
    removal.remove(post);
    record(moderator.user(), post.authorId(), ContentKind.POST, postId, post.createdAt());
  }

  @Override
  public CommentModeration authorizeComment(UUID moderator, UUID commentId) {
    var viewer = access.viewer(new UserId(moderator), true);
    var found = commentAccess.requireReadable(viewer, commentId);
    return new CommentModeration(
        viewer, found.rows().getFirst().postId().value(), commentId);
  }

  @Override
  public void removeComment(CommentModeration checked) {
    // Gỡ cùng lúc với người viết xoá hay chủ bài xoá: khoá dòng bài rồi mới đọc lại bình luận, ai
    // tới sau không còn thấy nên không ghi gì.
    var viewer = checked.moderator();
    var post =
        posts
            .lock(new PostId(checked.postId()))
            .filter(it -> viewer.access(it, true, true) != Access.NONE)
            .orElseThrow(CommentUnavailableException::new);
    var comment =
        comments
            .find(new CommentId(checked.commentId()))
            .orElseThrow(CommentUnavailableException::new);
    commentRemoval.remove(post, comment);
    record(
        viewer.user(),
        comment.authorId(),
        ContentKind.COMMENT,
        checked.commentId(),
        comment.createdAt());
  }

  private void record(
      UserId moderator, UserId author, ContentKind kind, UUID contentId, Instant contentAt) {
    var removed =
        ContentRemoval.of(moderator, author, kind, contentId, contentAt, clock.instant());
    removals.add(removed);
    if (removed.tellsAuthor()) {
      events.publish(new ContentRemoved(author.value(), kind, contentId, contentAt));
    }
  }
}
