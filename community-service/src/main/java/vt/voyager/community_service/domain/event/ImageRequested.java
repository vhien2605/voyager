package vt.voyager.community_service.domain.event;

import java.util.UUID;

/** Nhờ media-worker xử lý một ảnh vừa gửi. */
public record ImageRequested(UUID attachmentId, UUID ownerId, String objectKey)
    implements DomainEvent {}
