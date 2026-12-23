package vt.voyager.user_service.domain.event;

import java.util.UUID;

/** Kéo theo việc mất lời mời, bạn bè và theo dõi giữa hai người, nên không phát thêm event nào. */
public record UserBlocked(UUID blockerId, UUID blockedId) implements DomainEvent {}
