package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.UUID;

/** {@code Invitation}: lời mời kèm tên người được mời nếu biết. */
public record InvitationResponse(
    UUID id, UUID userId, String role, String status, Instant createdAt, MemberResponse invitee) {}
