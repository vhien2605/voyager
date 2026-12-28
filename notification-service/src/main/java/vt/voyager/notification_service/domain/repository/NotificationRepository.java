package vt.voyager.notification_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.notification_service.domain.aggregate.Notification;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.ContentKind;
import vt.voyager.notification_service.domain.value.Deed;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.UserId;

public interface NotificationRepository extends Repository<Notification> {
  /** Event của cùng một bài xử lý lần lượt, giữ tới hết giao dịch. Lấy trước khoá chuông. */
  void lockPost(UUID postId);

  /** Mọi thao tác ghi chuông của một người phải giữ khoá này tới hết giao dịch. */
  void lockBells(UserId... owners);

  /** Bỏ qua nếu việc này đã có thông báo. */
  List<BellChange> add(
      UserId recipient, NotificationKind kind, String sourceKey, UserId actor, Instant at);

  /**
   * Thêm người vào dòng chưa đọc cùng chỗ và đưa dòng đó lên đầu, id không đổi; chưa có thì mở dòng
   * mới.
   */
  List<BellChange> join(UserId recipient, Deed deed, String sourceKey, UserId actor, Instant at);

  List<BellChange> addContentRemoved(
      UserId recipient, ContentKind kind, Instant contentAt, String sourceKey, Instant at);

  List<BellChange> addReviewRemoved(
      UserId recipient,
      UUID placeId,
      String placeName,
      Instant reviewAt,
      String sourceKey,
      Instant at);

  List<BellChange> removeBySource(UserId recipient, String sourceKey);

  /** Rút một người khỏi mọi dòng, cả đã đọc, của một chỗ. */
  List<BellChange> removeActor(UserId recipient, String group, UserId actor);

  /** Những người có dòng chứa việc do các bình luận này. */
  List<UserId> recipientsOf(Collection<UUID> causes);

  List<BellChange> removeCauses(Collection<UUID> causes);

  /**
   * Xoá những gì giữa hai người, ở chuông của cả hai, xảy ra không muộn hơn {@code until}; việc của
   * bài thì tới {@code postUntil}. Chỉ trả về người có chuông đổi thật.
   */
  List<BellChange> removeBetween(UserId one, UserId other, Instant until, Instant postUntil);

  /** Mới nhất trước, chỉ các position nhỏ hơn {@code before}. */
  List<Notification> page(UserId recipient, long before, int limit);

  List<Notification> unread(UserId recipient, int limit);

  Optional<Notification> find(UserId recipient, long id);

  boolean markRead(UserId recipient, long id, Instant at);

  void markReadUpTo(UserId recipient, long position, Instant at);

  void purge(Instant before);
}
