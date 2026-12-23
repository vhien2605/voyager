package vt.voyager.notification_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.notification_service.domain.aggregate.Notification;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.UserId;

public interface NotificationRepository {
  /** Mọi thao tác ghi chuông của một người phải giữ khoá này tới hết giao dịch. */
  void lockBells(UserId... owners);

  /** Bỏ qua nếu việc này đã có thông báo. */
  List<BellChange> add(
      UserId recipient, NotificationKind kind, String sourceKey, UserId actor, Instant at);

  /** Thêm vào dòng chưa đọc nếu có và đưa dòng đó lên đầu; không thì mở dòng mới. */
  List<BellChange> addFollower(UserId recipient, UserId follower, UUID eventId, Instant at);

  List<BellChange> removeBySource(UserId recipient, String sourceKey);

  /**
   * Xoá những gì giữa hai người, ở chuông của cả hai, xảy ra không muộn hơn {@code until}. Chỉ trả
   * về người có chuông đổi thật.
   */
  List<BellChange> removeBetween(UserId one, UserId other, Instant until);

  /** Mới nhất trước, chỉ các id nhỏ hơn {@code before}. */
  List<Notification> page(UserId recipient, long before, int limit);

  List<Notification> unread(UserId recipient, int limit);

  Optional<Notification> find(UserId recipient, long id);

  boolean markRead(UserId recipient, long id, Instant at);

  void markReadUpTo(UserId recipient, long id, Instant at);

  void purge(Instant before);
}
