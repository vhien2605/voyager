package vt.voyager.place_service.domain.event;

import java.util.UUID;

/** Nhờ media-worker xử lý một ảnh vừa gắn vào đánh giá. */
public record ImageRequested(UUID attachmentId, UUID ownerId, String objectKey)
    implements DomainEvent {
  @Override
  public String type() {
    return "media.attachment.image.requested";
  }
}
