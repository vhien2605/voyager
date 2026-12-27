package vt.voyager.trip_service.adapter.inbound.restful.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import vt.voyager.trip_service.adapter.inbound.facade.MemberFacade;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.InvitationResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.MemberResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.PersonResponse;

/** Thành viên và lời mời của một Trip (FR-007, bảng Interfaces của 03-design). */
@RestController
@RequestMapping("/api/trips/{tripId}")
public class MemberController {
  private final MemberFacade members;

  public MemberController(MemberFacade members) {
    this.members = members;
  }

  @GetMapping("/invitable-friends")
  List<PersonResponse> invitable(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId) {
    return members.invitable(TripController.user(jwt), tripId);
  }

  @PostMapping("/invitations")
  ResponseEntity<List<InvitationResponse>> invite(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestBody(required = false) JsonNode body) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(members.invite(TripController.user(jwt), tripId, body));
  }

  @DeleteMapping("/invitations/{invitationId}")
  ResponseEntity<Void> cancel(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId, @PathVariable UUID invitationId) {
    members.cancel(TripController.user(jwt), tripId, invitationId);
    return ResponseEntity.noContent().build();
  }

  @PatchMapping("/members/{userId}")
  List<MemberResponse> changeRole(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @PathVariable UUID userId,
      @RequestBody(required = false) JsonNode body) {
    return members.changeRole(TripController.user(jwt), tripId, userId, body);
  }

  @DeleteMapping("/members/{userId}")
  ResponseEntity<Void> remove(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId, @PathVariable UUID userId) {
    members.remove(TripController.user(jwt), tripId, userId);
    return ResponseEntity.noContent().build();
  }
}
