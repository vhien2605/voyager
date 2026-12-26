package vt.voyager.messaging_service.domain.port;

import java.util.UUID;
import vt.voyager.messaging_service.domain.value.UserId;

/** Bài viết thuộc community-service; tin nhắn chỉ giữ mã bài gốc. */
public interface SharedPostPort {
  /**
   * Mã bài gốc khi người này gửi bài {@code postId} vào cuộc trò chuyện; ném {@code
   * PostUnavailableException} khi họ không xem được.
   */
  UUID originalToSend(UserId sender, UUID postId);
}
