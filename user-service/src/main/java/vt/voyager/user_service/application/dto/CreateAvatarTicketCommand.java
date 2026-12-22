package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record CreateAvatarTicketCommand(UUID userId, String contentType, Long contentLength) {}
