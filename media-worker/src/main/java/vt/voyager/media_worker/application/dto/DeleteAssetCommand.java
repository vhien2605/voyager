package vt.voyager.media_worker.application.dto;

import java.util.UUID;

public record DeleteAssetCommand(UUID eventId, UUID assetId) {}
