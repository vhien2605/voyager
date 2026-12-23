package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.UUID;

public record AvatarTicketResponse(UUID ticketId, String uploadUrl, Instant expiresAt) {}
