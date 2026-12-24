package vt.voyager.media_worker.application.dto;

import java.util.UUID;

public record ProcessImageCommand(UUID eventId, UUID userId, long requestSeq, String objectKey) {}
