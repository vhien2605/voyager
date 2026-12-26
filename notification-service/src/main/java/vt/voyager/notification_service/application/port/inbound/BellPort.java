package vt.voyager.notification_service.application.port.inbound;

import java.util.Collection;
import java.util.UUID;
import vt.voyager.notification_service.application.dto.BellResult;
import vt.voyager.notification_service.application.dto.BellSnapshot;

public interface BellPort {
  BellResult open(UUID me, Long cursor, int size);

  /** Các dòng {@code ids} còn hiện được, kèm số chưa đọc, để đẩy tới client. */
  BellSnapshot current(UUID me, Collection<Long> ids);

  /** Đếm tối đa 100, đủ để giao diện hiện "99+". */
  int unreadCount(UUID me);

  void read(UUID me, long id);

  void readUpTo(UUID me, long position);

  /** Xoá dữ liệu quá hạn giữ. */
  void purge();
}
