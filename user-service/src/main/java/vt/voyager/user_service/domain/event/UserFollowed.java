package vt.voyager.user_service.domain.event;

import java.util.UUID;

/** Chỉ khi có người bấm Theo dõi; kết bạn cũng tạo Follow nhưng không phát event này. */
public record UserFollowed(UUID followerId, UUID followeeId) implements DomainEvent {}
