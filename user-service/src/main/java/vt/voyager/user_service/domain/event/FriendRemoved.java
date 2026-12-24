package vt.voyager.user_service.domain.event;

import java.util.UUID;

public record FriendRemoved(UUID userA, UUID userB) implements DomainEvent {}
