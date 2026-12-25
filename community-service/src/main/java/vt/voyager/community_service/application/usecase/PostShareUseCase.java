package vt.voyager.community_service.application.usecase;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.PostCard;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.port.inbound.PostCardPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Chia sẻ bài lên trang và vào cuộc trò chuyện, và thẻ bài. */
@RequiredArgsConstructor
public class PostShareUseCase implements PostCardPort {
  private static final int MAX_CARDS = 20;

  private final PostRepository posts;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;

  /** Bài chia sẻ không mang file. */
  public void refuseFiles(UUID sharedPostId, List<UUID> attachmentIds) {
    if (sharedPostId != null && attachmentIds != null && !attachmentIds.isEmpty()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }

  /** Ngoài giao dịch: bản nháp trỏ về bài gốc; không phải bài chia sẻ thì giữ nguyên. */
  public Post prepare(Viewer viewer, Post draft, UUID sharedPostId) {
    return sharedPostId == null ? draft : draft.sharing(original(viewer, sharedPostId));
  }

  /** Ngoài giao dịch: mã bài gốc sẽ gửi vào cuộc trò chuyện. */
  public UUID originalToSend(UserId me, UUID postId) {
    return original(access.viewer(me, false), postId);
  }

  /** Trong giao dịch đăng, sau khoá người đăng: kiểm lại bài gốc rồi cộng một lượt. */
  public void count(Viewer viewer, Post draft) {
    if (draft.sharedPostId() == null) {
      return;
    }
    // Đếm sót khi nhiều người cùng chia sẻ (lost update), cộng vào bài vừa xoá hay vừa thu hẹp:
    // khoá dòng bài gốc, kiểm lại quyền rồi mới đọc số.
    var original = access.lock(viewer, draft.sharedPostId());
    posts.setShareCount(original.id(), original.shareCount() + 1);
  }

  /** Trong giao dịch xoá, đã khoá bài sắp xoá (bài chia sẻ khoá trước, bài gốc khoá sau). */
  public void release(Post removed) {
    if (removed.sharedPostId() == null) {
      return;
    }
    // Hai bài chia sẻ xoá cùng lúc (lost update): khoá dòng bài gốc rồi mới đọc số.
    posts
        .lock(removed.sharedPostId())
        .ifPresent(it -> posts.setShareCount(it.id(), it.shareCount() - 1));
  }

  @Override
  public List<PostCard> cards(UUID me, boolean moderator, List<UUID> ids) {
    if (ids.isEmpty() || ids.size() > MAX_CARDS || ids.stream().anyMatch(it -> it == null)) {
      throw new InvalidFieldException("ids");
    }
    var viewer = access.viewer(new UserId(me), moderator);
    // Thẻ không phải mở bằng link: cùng điều kiện với danh sách.
    var found =
        views.of(viewer, posts.findVisible(viewer, ids)).stream()
            .collect(Collectors.toMap(it -> it.post().id(), Function.<PostView>identity()));
    return ids.stream().distinct().map(id -> new PostCard(id, found.get(id))).toList();
  }

  /** Phải xem được bài được bấm; chia sẻ bài chia sẻ thì quyền của bài gốc mới quyết. */
  private UUID original(Viewer viewer, UUID postId) {
    var post = access.requireFull(viewer, postId);
    return post.sharedPostId() == null
        ? post.id()
        : access.requireFull(viewer, post.sharedPostId()).id();
  }
}
