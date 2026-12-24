package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record MediaFailedCommand(UUID eventId, UUID userId, long requestSeq, String reason) {}
