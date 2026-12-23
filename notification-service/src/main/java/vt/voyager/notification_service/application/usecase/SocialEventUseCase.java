package vt.voyager.notification_service.application.usecase;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import vt.voyager.notification_service.application.dto.SocialEventCommand;
import vt.voyager.notification_service.application.port.inbound.SocialEventPort;
import vt.voyager.notification_service.domain.repository.InboxRepository;
import vt.voyager.notification_service.domain.repository.NotificationRepository;
import vt.voyager.notification_service.domain.repository.SocialHistoryRepository;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.UserId;

/** Event có thể lặp, tới sai thứ tự và được xử lý song song. */
@RequiredArgsConstructor
public class SocialEventUseCase implements SocialEventPort {
  private final InboxRepository inbox;
  private final NotificationRepository notifications;
  private final SocialHistoryRepository history;
  private final Clock clock;

  @Override
  public void handle(SocialEventCommand event) {
    var from = new UserId(event.from());
    var to = new UserId(event.to());
    // Khoá trước khi đọc: mời và huỷ cùng một lời mời không được xử lý chồng lên nhau.
    notifications.lockBells(from, to);
    if (!inbox.markReceived(event.eventId())) {
      return;
    }
    if (event.type() != SocialEventCommand.Type.BLOCKED
        && history.isBeforeCutOff(from, to, event.occurredAt())) {
      return;
    }
    switch (event.type()) {
      case REQUESTED -> {
        if (!history.isClosed(event.requestId())) {
          notifications.add(
              to,
              NotificationKind.FRIEND_REQUEST,
              requestKey(event),
              from,
              event.occurredAt());
        }
      }
      case CLOSED -> {
        history.closeRequest(event.requestId(), clock.instant());
        notifications.removeBySource(to, requestKey(event));
      }
      case ACCEPTED ->
          notifications.add(
              from,
              NotificationKind.FRIEND_ACCEPTED,
              "accepted:" + event.requestId(),
              to,
              event.occurredAt());
      case FOLLOWED -> notifications.addFollower(to, from, event.eventId(), event.occurredAt());
      case BLOCKED -> {
        history.cutOff(from, to, event.occurredAt());
        notifications.removeBetween(from, to, event.occurredAt());
      }
      case REMOVED -> {
        // Huỷ kết bạn không báo cho ai.
      }
    }
  }

  private static String requestKey(SocialEventCommand event) {
    return "request:" + event.requestId();
  }
}
