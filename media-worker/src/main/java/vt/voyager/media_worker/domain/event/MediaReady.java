package vt.voyager.media_worker.domain.event;

import java.util.UUID;

public record MediaReady(UUID userId, long requestSeq, UUID assetId, String url512, String url128)
    implements DomainEvent {}
