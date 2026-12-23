package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record ChangeUsernameCommand(UUID userId, String username) {}
