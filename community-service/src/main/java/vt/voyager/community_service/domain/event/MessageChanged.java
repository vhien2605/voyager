package vt.voyager.community_service.domain.event;

import java.util.List;
import java.util.UUID;

/** Một tin đã đổi (thu hồi): client hỏi lại theo số, không kèm nội dung. */
public record MessageChanged(UUID conversationId, long seq, List<UUID> recipientIds)
    implements DomainEvent {}
