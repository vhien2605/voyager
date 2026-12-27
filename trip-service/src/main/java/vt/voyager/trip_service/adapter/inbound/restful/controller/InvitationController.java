package vt.voyager.trip_service.adapter.inbound.restful.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.trip_service.adapter.inbound.facade.MemberFacade;
import vt.voyager.trip_service.adapter.inbound.restful.Revisions;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.InvitationForMeResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripDetailResponse;

/** Lời mời gửi tới người gọi (FR-007). Lời mời của người khác là 404. */
@RestController
@RequestMapping("/api/trip-invitations")
public class InvitationController {
  private final MemberFacade members;

  public InvitationController(MemberFacade members) {
    this.members = members;
  }

  @GetMapping
  List<InvitationForMeResponse> mine(@AuthenticationPrincipal Jwt jwt) {
    return members.mine(TripController.user(jwt));
  }

  @PostMapping("/{invitationId}/accept")
  ResponseEntity<TripDetailResponse> accept(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID invitationId) {
    var trip = members.accept(TripController.user(jwt), invitationId);
    return ResponseEntity.ok().header(HttpHeaders.ETAG, Revisions.etag(trip.revision())).body(trip);
  }

  @PostMapping("/{invitationId}/decline")
  ResponseEntity<Void> decline(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID invitationId) {
    members.decline(TripController.user(jwt), invitationId);
    return ResponseEntity.noContent().build();
  }
}
