package vt.voyager.user_service.application.dto;

import java.util.UUID;

/** {@code email} là claim trong token, có thể cũ tới 5 phút hoặc không có. */
public record SyncEmailCommand(UUID userId, String email) {}
