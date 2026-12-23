package vt.voyager.user_service.domain.event;

import java.util.UUID;

public record FriendRequestClosed(UUID requestId, UUID fromId, UUID toId) implements DomainEvent {}
