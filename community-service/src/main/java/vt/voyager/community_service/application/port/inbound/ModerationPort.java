package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.CommentModeration;
import vt.voyager.community_service.domain.value.Viewer;

/** Gỡ nội dung; người gọi đã qua kiểm role MODERATOR trở lên. */
public interface ModerationPort {
  /** Ngoài giao dịch: phải xem được bài mới gỡ được. */
  Viewer authorizePost(UUID moderator, UUID postId);

  /** Trong giao dịch. */
  void removePost(Viewer moderator, UUID postId);

  /** Ngoài giao dịch: phải đọc được bình luận mới gỡ được. */
  CommentModeration authorizeComment(UUID moderator, UUID commentId);

  /** Trong giao dịch. */
  void removeComment(CommentModeration checked);
}
