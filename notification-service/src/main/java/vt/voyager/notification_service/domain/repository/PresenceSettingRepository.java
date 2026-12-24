package vt.voyager.notification_service.domain.repository;

import java.util.Collection;
import java.util.Set;
import vt.voyager.notification_service.domain.value.UserId;

/** Cài đặt hiện trạng thái online; mặc định là bật. */
public interface PresenceSettingRepository {
  boolean visible(UserId user);

  /** Trong số này, những ai đang tắt. */
  Set<UserId> hidden(Collection<UserId> users);

  /** Ghi đè trong một câu lệnh, lần ghi sau cùng thắng. */
  void save(UserId user, boolean visible);
}
