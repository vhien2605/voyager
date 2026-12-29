package vt.voyager.place_service.domain.event;

import java.time.Instant;
import java.util.UUID;

/** Đánh giá bị gỡ; notification-service báo người viết. Tên địa điểm để chuông khỏi phải hỏi lại. */
public record ReviewRemoved(UUID recipientId, UUID placeId, String placeName, Instant reviewAt)
    implements DomainEvent {
  @Override
  public String type() {
    return "review.removed";
  }
}
