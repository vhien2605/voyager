package vt.voyager.notification_service.domain.aggregate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.Person;
import vt.voyager.notification_service.domain.value.UserId;

/**
 * Một dòng trong chuông. {@code actors} là những người gần nhất, {@code actorCount} là tổng số
 * người; chỉ dòng gom người theo dõi mới có nhiều hơn một người.
 */
public record Notification(
    long id,
    NotificationKind kind,
    Instant createdAt,
    boolean read,
    List<UserId> actors,
    int actorCount) {

  /** Người bị khoá không có trong danh bạ nên không hiện và không được đếm. */
  public List<Person> visibleIn(Map<UserId, Person> directory) {
    return actors.stream().filter(directory::containsKey).map(directory::get).toList();
  }

  public int visibleCount(Map<UserId, Person> directory) {
    return actorCount - (actors.size() - visibleIn(directory).size());
  }
}
