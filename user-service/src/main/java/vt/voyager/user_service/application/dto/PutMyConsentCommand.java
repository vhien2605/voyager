package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record PutMyConsentCommand(UUID userId, String dataGroup, Boolean enabled) {}
