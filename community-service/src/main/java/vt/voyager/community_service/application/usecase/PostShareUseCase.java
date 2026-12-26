package vt.voyager.community_service.application.usecase;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostCard;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.port.inbound.PostCardPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.PostIndexChanged;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.PostPublishingException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Chia sẻ bài lên trang và vào cuộc trò chuyện, và thẻ bài. */
@RequiredArgsConstructor
public class PostShareUseCase implements PostCardPort {
  private static final int MAX_CARDS = 20;

  private final PostRepository posts;
  private final PostQueryPort query;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final EventPublisherPort events;

  /** Bài chia sẻ không mang file. */
  public void refuseFiles(UUID sharedPostId, List<UUID> attachmentIds) {
    if (sharedPostId != null && attachmentIds != null && !attachmentIds.isEmpty()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }

  @Override
  public UUID originalToSend(UUID me, UUID postId) {
    try {
      return originalOf(access.viewer(new UserId(me), false), postId);
    } catch (PostPublishingException e) {
      // messaging-service nhận 404 với mọi người, người đăng cũng vậy.
      throw new PostUnavailableException();
    }
  }

  /**
   * Ngoài giao dịch: bài gốc khi chia sẻ bài này. Phải xem được bài được bấm; chia sẻ bài chia sẻ thì
   * quyền của bài gốc mới quyết.
   */
  public UUID originalOf(Viewer viewer, UUID postId) {
    var post = access.requireFull(viewer, postId);
    return post.sharedPostId() == null
        ? post.id().value()
        : access.requireFull(viewer, post.sharedPostId()).id().value();
  }

  /** Trong giao dịch đăng, sau khoá người đăng: bài gốc phải còn xem được. */
  public void verify(Viewer viewer, Post draft) {
    if (draft.sharedPostId() != null) {
      // Bài gốc vừa bị xoá hay thu hẹp: khoá dòng rồi kiểm lại quyền.
      access.lock(viewer, draft.sharedPostId());
    }
  }

  /** Trong giao dịch, đã khoá bài chia sẻ vừa hiện (bài chia sẻ khoá trước, bài gốc khoá sau). */
  public void count(Post published) {
    change(published, 1);
  }

  /** Trong giao dịch xoá, đã khoá bài sắp xoá. Bài chưa từng hiện thì chưa được cộng. */
  public void release(Post removed) {
    if (removed.published()) {
      change(removed, -1);
    }
  }

  private void change(Post share, int step) {
    if (share.sharedPostId() == null) {
      return;
    }
    // Hai bài chia sẻ cùng hiện hay cùng xoá (lost update): khoá dòng bài gốc rồi mới đọc số.
    posts
        .lock(new PostId(share.sharedPostId()))
        .ifPresent(
            original -> {
              original.countShares(step);
              posts.saveCounts(original);
              events.publish(
                  new PostIndexChanged(original.id().value(), original.indexVersion()));
            });
  }

  @Override
  public List<PostCard> cards(UUID me, boolean moderator, List<UUID> ids) {
    if (ids.isEmpty() || ids.size() > MAX_CARDS || ids.stream().anyMatch(it -> it == null)) {
      throw new InvalidFieldException("ids");
    }
    var viewer = access.viewer(new UserId(me), moderator);
    // Thẻ không phải mở bằng link: cùng điều kiện với danh sách.
    var found =
        views.of(viewer, query.findVisible(viewer, ids)).stream()
            .collect(Collectors.toMap(it -> it.post().id().value(), Function.<PostView>identity()));
    return ids.stream().distinct().map(id -> new PostCard(id, found.get(id))).toList();
  }
}
