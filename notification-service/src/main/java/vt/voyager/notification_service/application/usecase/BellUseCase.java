package vt.voyager.notification_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.notification_service.application.dto.BellResult;
import vt.voyager.notification_service.application.port.inbound.BellPort;
import vt.voyager.notification_service.domain.aggregate.Notification;
import vt.voyager.notification_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.notification_service.domain.exception.InvalidFieldException;
import vt.voyager.notification_service.domain.exception.NotificationNotFoundException;
import vt.voyager.notification_service.domain.port.UserDirectoryPort;
import vt.voyager.notification_service.domain.repository.NotificationRepository;
import vt.voyager.notification_service.domain.repository.SocialHistoryRepository;
import vt.voyager.notification_service.domain.value.Person;
import vt.voyager.notification_service.domain.value.UserId;

@RequiredArgsConstructor
public class BellUseCase implements BellPort {
  private static final int MAX_SIZE = 20;
  private static final int MAX_COUNT = 100;
  private static final int SHOWN_PEOPLE = 3;
  private static final Duration KEEP_NOTIFICATIONS = Duration.ofDays(90);
  private static final Duration KEEP_HISTORY = Duration.ofDays(7);

  private final NotificationRepository notifications;
  private final SocialHistoryRepository history;
  private final UserDirectoryPort directory;
  private final Clock clock;

  @Override
  public BellResult open(UUID me, Long cursor, int size) {
    if (size < 1 || size > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    if (cursor != null && cursor < 1) {
      throw new InvalidFieldException("cursor");
    }
    var recipient = new UserId(me);
    long before = cursor == null ? Long.MAX_VALUE : cursor;
    var lines = new ArrayList<BellResult.Line>();
    // Dòng của người bị khoá bị bỏ, nên đọc tiếp tới khi đủ trang và biết còn trang sau hay không.
    while (lines.size() <= size) {
      List<Notification> found = notifications.page(recipient, before, size + 1);
      lines.addAll(visible(found));
      if (found.size() <= size) {
        break;
      }
      before = found.getLast().id();
    }
    if (lines.size() <= size) {
      return new BellResult(lines, null);
    }
    var page = List.copyOf(lines.subList(0, size));
    return new BellResult(page, page.getLast().id());
  }

  @Override
  public Optional<BellResult.Line> line(UUID me, long id) {
    var found = notifications.find(new UserId(me), id).map(List::of).orElse(List.of());
    return visible(found).stream().findFirst();
  }

  @Override
  public int unreadCount(UUID me) {
    return visible(notifications.unread(new UserId(me), MAX_COUNT)).size();
  }

  @Override
  public void read(UUID me, long id) {
    var recipient = new UserId(me);
    notifications.lockBells(recipient);
    if (!notifications.markRead(recipient, id, clock.instant())) {
      throw new NotificationNotFoundException();
    }
  }

  @Override
  public void readUpTo(UUID me, long id) {
    var recipient = new UserId(me);
    notifications.lockBells(recipient);
    notifications.markReadUpTo(recipient, id, clock.instant());
  }

  @Override
  public void purge() {
    notifications.purge(clock.instant().minus(KEEP_NOTIFICATIONS));
    history.purge(clock.instant().minus(KEEP_HISTORY));
  }

  private List<BellResult.Line> visible(List<Notification> found) {
    Map<UserId, Person> people = people(found);
    return found.stream()
        .filter(it -> it.visibleCount(people) > 0)
        .map(
            it ->
                new BellResult.Line(
                    it.id(),
                    it.kind().name(),
                    it.createdAt(),
                    it.read(),
                    it.visibleIn(people).stream().limit(SHOWN_PEOPLE).toList(),
                    it.visibleCount(people)))
        .toList();
  }

  private Map<UserId, Person> people(List<Notification> found) {
    var ids = found.stream().flatMap(it -> it.actors().stream()).collect(Collectors.toSet());
    try {
      return directory.find(ids);
    } catch (DirectoryUnavailableException e) {
      // Không biết ai bị khoá: vẫn mở chuông, chỉ thiếu tên và ảnh.
      return ids.stream().collect(Collectors.toMap(Function.identity(), Person::unknown));
    }
  }
}
