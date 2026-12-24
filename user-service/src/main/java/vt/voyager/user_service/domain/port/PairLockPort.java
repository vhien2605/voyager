package vt.voyager.user_service.domain.port;

import vt.voyager.user_service.domain.value.UserId;

/**
 * Mọi thao tác đổi quan hệ giữa hai User phải lấy khoá này trước tiên, trước cả khoá dòng của
 * User. Khoá tự nhả khi giao dịch kết thúc.
 */
public interface PairLockPort {
  void lock(UserId one, UserId other);
}
