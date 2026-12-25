package vt.voyager.community_service.domain.event;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.ContentKind;

/** Nội dung bị gỡ: báo người viết, không nêu ai gỡ. */
public record ContentRemoved(
    UUID recipientId, ContentKind contentKind, UUID contentId, Instant contentAt)
    implements DomainEvent {}
