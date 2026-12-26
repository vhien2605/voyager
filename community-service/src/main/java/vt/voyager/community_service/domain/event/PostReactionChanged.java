package vt.voyager.community_service.domain.event;

import java.util.UUID;

/**
 * Một người vừa bắt đầu hoặc thôi bày tỏ ở bài (hoặc bình luận) của người khác, cho chuông. {@code
 * revision} cho bên nhận biết việc nào xảy ra sau.
 */
public record PostReactionChanged(
    UUID postId, UUID commentId, UUID ownerId, UUID actorId, boolean present, long revision)
    implements DomainEvent {}
