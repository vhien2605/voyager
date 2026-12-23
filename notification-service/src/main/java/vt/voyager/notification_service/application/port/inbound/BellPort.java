package vt.voyager.notification_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.notification_service.application.dto.BellResult;

public interface BellPort {
  BellResult open(UUID me, Long cursor, int size);

  /** Đếm tối đa 100, đủ để giao diện hiện "99+". */
  int unreadCount(UUID me);

  void read(UUID me, long id);

  void readUpTo(UUID me, long id);

  /** Xoá dữ liệu quá hạn giữ. */
  void purge();
}
