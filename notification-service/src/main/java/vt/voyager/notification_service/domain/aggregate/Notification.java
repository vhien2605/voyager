package vt.voyager.notification_service.domain.aggregate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.notification_service.domain.value.ContentKind;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.Person;
import vt.voyager.notification_service.domain.value.UserId;

/**
 * Một dòng trong chuông. {@code actors} là những người gần nhất, {@code actorCount} là tổng số
 * người; {@code position} là chỗ đứng trong chuông, tăng mỗi lần có việc gộp thêm.
 */
public record Notification(
    Long id,
    long position,
    NotificationKind kind,
    Instant createdAt,
    boolean read,
    List<UserId> actors,
    int actorCount,
    UUID postId,
    UUID commentId,
    ContentKind contentKind,
    Instant contentAt,
    UUID placeId,
    String placeName)
    implements Aggregate<Long> {

  /** Người bị khoá không có trong danh bạ nên không hiện và không được đếm. */
  public List<Person> visibleIn(Map<UserId, Person> directory) {
    return actors.stream().filter(directory::containsKey).map(directory::get).toList();
  }

  public int visibleCount(Map<UserId, Person> directory) {
    return actorCount - (actors.size() - visibleIn(directory).size());
  }

  /** Dòng báo nội dung bị gỡ không có người nhưng luôn hiện. */
  public boolean shownIn(Map<UserId, Person> directory) {
    return kind == NotificationKind.CONTENT_REMOVED
        || kind == NotificationKind.REVIEW_REMOVED
        || visibleCount(directory) > 0;
  }
}
