package vt.voyager.user_service.application.dto;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public record AvatarTicketResult(UUID ticketId, URI uploadUrl, Instant expiresAt) {}
