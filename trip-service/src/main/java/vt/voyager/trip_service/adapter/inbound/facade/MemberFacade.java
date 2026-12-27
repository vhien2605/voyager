package vt.voyager.trip_service.adapter.inbound.facade;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.InvitationForMeResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.InvitationResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.MemberResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.PersonResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripDetailResponse;
import vt.voyager.trip_service.application.usecase.InvitationUseCase;
import vt.voyager.trip_service.application.usecase.MembershipUseCase;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.value.TripRole;

/** Cửa từ REST vào thành viên và lời mời (C-07); đọc và kiểm dạng của request. */
@Component
public class MemberFacade {
  static final int MAX_INVITEES = 20;

  private final InvitationUseCase invitations;
  private final MembershipUseCase memberships;

  public MemberFacade(InvitationUseCase invitations, MembershipUseCase memberships) {
    this.invitations = invitations;
    this.memberships = memberships;
  }

  public List<PersonResponse> invitable(UUID user, UUID tripId) {
    return invitations.invitable(user, tripId).stream()
        .map(p -> new PersonResponse(p.userId(), p.displayName(), p.username(), p.avatarUrl()))
        .toList();
  }

  /** Body {@code {userIds: [UUID] (1–20, không trùng), role: EDITOR|VIEWER}}. */
  public List<InvitationResponse> invite(UUID user, UUID tripId, JsonNode body) {
    object(body);
    JsonNode ids = body.get("userIds");
    if (ids == null || !ids.isArray() || ids.isEmpty() || ids.size() > MAX_INVITEES) {
      throw new InvalidInputException("userIds", "SIZE");
    }
    var unique = new LinkedHashSet<UUID>();
    for (JsonNode id : ids) {
      if (!id.isString()) {
        throw new InvalidInputException("userIds", "INVALID");
      }
      unique.add(ItineraryFacade.uuid("userIds", id.asString()));
    }
    TripRole role = role(body);
    return invitations.invite(user, tripId, new ArrayList<>(unique), role).stream()
        .map(v -> TripResponses.invitation(v.invitation(), v.invitee()))
        .toList();
  }

  public void cancel(UUID user, UUID tripId, UUID invitationId) {
    invitations.cancel(user, tripId, invitationId);
  }

  /** Body {@code {role: EDITOR|VIEWER}}; trả danh sách thành viên mới. */
  public List<MemberResponse> changeRole(UUID user, UUID tripId, UUID memberId, JsonNode body) {
    object(body);
    return memberships.changeRole(user, tripId, memberId, role(body)).stream()
        .map(m -> TripResponses.member(m.person(), m.member().role().name()))
        .toList();
  }

  public void remove(UUID user, UUID tripId, UUID memberId) {
    memberships.remove(user, tripId, memberId);
  }

  public List<InvitationForMeResponse> mine(UUID user) {
    return invitations.mine(user).stream()
        .map(
            m ->
                new InvitationForMeResponse(
                    m.invitation().id(),
                    m.invitation().role().name(),
                    m.invitation().createdAt(),
                    new InvitationForMeResponse.TripRef(m.tripId(), m.tripName()),
                    TripResponses.member(m.owner(), TripRole.OWNER.name())))
        .toList();
  }

  public TripDetailResponse accept(UUID user, UUID invitationId) {
    return TripResponses.detail(invitations.accept(user, invitationId), null);
  }

  public void decline(UUID user, UUID invitationId) {
    invitations.decline(user, invitationId);
  }

  private static void object(JsonNode body) {
    if (body == null || !body.isObject()) {
      throw new InvalidInputException("body", "UNREADABLE");
    }
  }

  /** Chỉ EDITOR hoặc VIEWER. */
  private static TripRole role(JsonNode body) {
    String text = ItineraryFacade.text(body, "role");
    if (!"EDITOR".equals(text) && !"VIEWER".equals(text)) {
      throw new InvalidInputException("role", "INVALID");
    }
    return TripRole.valueOf(text);
  }
}
