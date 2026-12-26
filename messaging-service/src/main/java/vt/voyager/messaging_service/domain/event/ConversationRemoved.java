package vt.voyager.messaging_service.domain.event;

import java.util.UUID;

/** Cuộc trò chuyện và mọi tin của nó đã bị xoá thật; chỉ để Search index xoá theo. */
public record ConversationRemoved(UUID conversationId) implements DomainEvent {}
