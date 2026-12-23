package vt.voyager.notification_service.application.dto;

import java.time.Instant;

public record IssuedTicket(String ticket, Instant expiresAt) {}
