package vt.voyager.messaging_service.domain.event;

import java.util.UUID;

/** Nhờ media-worker xử lý một video vừa gửi. */
public record VideoRequested(UUID attachmentId, UUID ownerId, String objectKey)
    implements DomainEvent {}
