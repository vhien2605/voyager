package vt.voyager.messaging_service.domain.event;

import java.util.List;
import java.util.UUID;

public record ConversationChanged(UUID conversationId, List<UUID> recipientIds)
    implements DomainEvent {}
