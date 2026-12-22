package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record ActivityQuery(UUID userId, int page, int size) {}
