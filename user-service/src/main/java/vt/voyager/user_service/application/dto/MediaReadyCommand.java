package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record MediaReadyCommand(
    UUID eventId, UUID userId, long requestSeq, UUID assetId, String url512, String url128) {}
