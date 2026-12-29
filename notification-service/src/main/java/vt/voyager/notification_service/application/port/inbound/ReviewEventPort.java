package vt.voyager.notification_service.application.port.inbound;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.notification_service.domain.value.BellChange;

public interface ReviewEventPort {
  /** Trả về chuông vừa đổi; event lặp thì rỗng. */
  List<BellChange> removed(
      UUID eventId,
      Instant occurredAt,
      UUID recipientId,
      UUID placeId,
      String placeName,
      Instant reviewAt);
}
