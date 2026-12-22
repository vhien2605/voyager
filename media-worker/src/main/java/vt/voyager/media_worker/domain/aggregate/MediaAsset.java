package vt.voyager.media_worker.domain.aggregate;

import java.time.Instant;
import java.util.UUID;

public record MediaAsset(UUID assetId, UUID ownerId, long requestSeq, Instant createdAt) {}
