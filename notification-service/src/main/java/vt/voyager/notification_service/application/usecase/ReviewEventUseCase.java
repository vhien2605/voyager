package vt.voyager.notification_service.application.usecase;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.notification_service.application.port.inbound.ReviewEventPort;
import vt.voyager.notification_service.domain.repository.InboxRepository;
import vt.voyager.notification_service.domain.repository.NotificationRepository;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.UserId;

@RequiredArgsConstructor
public class ReviewEventUseCase implements ReviewEventPort {
  private final InboxRepository inbox;
  private final NotificationRepository notifications;

  @Override
  public List<BellChange> removed(
      UUID eventId,
      Instant occurredAt,
      UUID recipientId,
      UUID placeId,
      String placeName,
      Instant reviewAt) {
    var recipient = new UserId(recipientId);
    notifications.lockBells(recipient);
    if (!inbox.markReceived(eventId)) {
      return List.of();
    }
    return notifications.addReviewRemoved(
        recipient, placeId, placeName, reviewAt, "review:" + eventId, occurredAt);
  }
}
