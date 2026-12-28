package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.domain.value.UserId;

public interface AccountLockPort {
  /**
   * Hỏi user-service; gọi ngoài giao dịch.
   *
   * @throws vt.voyager.place_service.domain.exception.AccountDirectoryUnavailableException khi không hỏi được
   */
  boolean isLocked(UserId user);

  /** Trong một giao dịch: đổi cờ, ẩn hoặc hiện đánh giá và sửa điểm. Cờ đã đúng thì không làm gì. */
  void apply(UserId user, boolean locked);

  /** Xếp hàng đọc lại mọi tài khoản có cờ lệch danh sách; không hỏi được thì bỏ lượt. */
  void sweep();
}
