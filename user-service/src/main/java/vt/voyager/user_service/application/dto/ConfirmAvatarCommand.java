package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record ConfirmAvatarCommand(UUID userId, UUID ticketId) {}
