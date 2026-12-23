package vt.voyager.media_worker.domain.event;

import java.util.UUID;

public record MediaFailed(UUID userId, long requestSeq, String reason) implements DomainEvent {}
