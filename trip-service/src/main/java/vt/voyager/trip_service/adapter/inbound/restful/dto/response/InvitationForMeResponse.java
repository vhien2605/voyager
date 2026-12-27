package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.UUID;

/** {@code InvitationForMe}: lời mời chờ của người gọi. */
public record InvitationForMeResponse(
    UUID id, String role, Instant createdAt, TripRef trip, MemberResponse owner) {
  public record TripRef(UUID id, String name) {}
}
