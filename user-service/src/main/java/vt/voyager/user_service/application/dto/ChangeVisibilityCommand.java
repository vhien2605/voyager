package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record ChangeVisibilityCommand(UUID userId, String visibility) {}
