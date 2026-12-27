package vt.voyager.trip_service.adapter.inbound.restful.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import vt.voyager.trip_service.adapter.inbound.facade.VersionFacade;
import vt.voyager.trip_service.adapter.inbound.restful.Revisions;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.ItineraryResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.VersionResponse;

/** Itinerary Version (FR-014, bảng Interfaces của 03-design). */
@RestController
@RequestMapping("/api/trips/{tripId}/itinerary/versions")
public class VersionController {
  private final VersionFacade versions;

  public VersionController(VersionFacade versions) {
    this.versions = versions;
  }

  @GetMapping
  List<VersionResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId) {
    return versions.list(TripController.user(jwt), tripId);
  }

  @PostMapping
  ResponseEntity<VersionResponse> save(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @RequestBody(required = false) JsonNode body) {
    var saved =
        versions.save(TripController.user(jwt), tripId, Revisions.expected(ifMatch), body);
    return ResponseEntity.status(HttpStatus.CREATED)
        .header(HttpHeaders.ETAG, Revisions.etag(saved.revision()))
        .body(saved.version());
  }

  /** Xem trước: không có ETag vì không phải lịch trình hiện hành. */
  @GetMapping("/{number}")
  ItineraryResponse preview(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId, @PathVariable int number) {
    return versions.preview(TripController.user(jwt), tripId, number);
  }

  @PostMapping("/{number}/restore")
  ResponseEntity<ItineraryResponse> restore(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @PathVariable int number,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
    var view =
        versions.restore(TripController.user(jwt), tripId, number, Revisions.expected(ifMatch));
    return ResponseEntity.ok()
        .header(HttpHeaders.ETAG, Revisions.etag(view.revision()))
        .body(view);
  }
}
