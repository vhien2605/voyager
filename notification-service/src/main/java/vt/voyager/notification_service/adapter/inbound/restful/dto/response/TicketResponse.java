package vt.voyager.notification_service.adapter.inbound.restful.dto.response;

import java.time.Instant;

public record TicketResponse(String ticket, Instant expiresAt) {}
