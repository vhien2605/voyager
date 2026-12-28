package vt.voyager.place_service.domain.port;

import vt.voyager.place_service.domain.value.UserId;

public interface ProfileAccessPort {
  /**
   * Hỏi ngay lúc gọi, không nhớ.
   *
   * @throws vt.voyager.place_service.domain.exception.ProfileAccessUnavailableException khi không hỏi được
   */
  boolean visible(UserId viewer, UserId owner);
}
