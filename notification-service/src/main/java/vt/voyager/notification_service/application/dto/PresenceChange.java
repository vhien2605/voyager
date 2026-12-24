package vt.voyager.notification_service.application.dto;

import java.util.UUID;

public record PresenceChange(UUID userId, boolean online) {}
