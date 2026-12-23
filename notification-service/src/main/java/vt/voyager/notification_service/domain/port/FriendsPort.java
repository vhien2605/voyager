package vt.voyager.notification_service.domain.port;

import java.util.Set;
import vt.voyager.notification_service.domain.value.UserId;

public interface FriendsPort {
  /**
   * Bạn bè của một người, không gồm tài khoản bị khoá.
   *
   * @throws vt.voyager.notification_service.domain.exception.DirectoryUnavailableException khi không hỏi được
   */
  Set<UserId> friendsOf(UserId user);

  /** Quan hệ giữa hai người vừa đổi: kết quả lấy từ trước không được dùng nữa. Không ném lỗi. */
  void forget(UserId one, UserId other);
}
