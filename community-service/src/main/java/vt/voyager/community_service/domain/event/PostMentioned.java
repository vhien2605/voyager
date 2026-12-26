package vt.voyager.community_service.domain.event;

import java.util.List;
import java.util.UUID;

/** Có người mới được nhắc, cho chuông: chỉ mã. {@code commentId} trống khi chính bài nhắc. */
public record PostMentioned(UUID postId, UUID commentId, UUID actorId, List<UUID> recipientIds)
    implements DomainEvent {}
