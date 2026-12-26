package vt.voyager.messaging_service.domain.event;

import java.util.List;
import java.util.UUID;

/** Chỉ báo có tin mới: không kèm nội dung. */
public record MessageCreated(UUID conversationId, long seq, List<UUID> recipientIds)
    implements DomainEvent {}
