package vt.voyager.community_service.domain.event;

import java.time.Instant;
import java.util.UUID;

/** Lệnh của Saga: lập chỉ mục bài này trước {@code deadline} rồi trả lời. */
public record PostIndexRequested(UUID postId, long version, Instant deadline)
    implements DomainEvent {}
