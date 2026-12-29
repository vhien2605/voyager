package vt.voyager.place_service.domain.port;

import vt.voyager.place_service.domain.value.UserId;

/** Xếp một tài khoản vào hàng chờ đọc lại trạng thái khoá; mất thì lượt soát sau gửi lại. */
public interface AccountRecheckPort {
  void request(UserId user);
}
