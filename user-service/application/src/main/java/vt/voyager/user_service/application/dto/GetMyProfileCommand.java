package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record GetMyProfileCommand(UUID userId, String email, String name) {}
