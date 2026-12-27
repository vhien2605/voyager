package vt.voyager.trip_service.adapter.inbound.restful.controller;

import java.util.UUID;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import vt.voyager.trip_service.adapter.inbound.facade.ItineraryFacade;
import vt.voyager.trip_service.adapter.inbound.restful.Revisions;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.ActivityRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.ItineraryResponse;

/** Lịch trình hiện hành và Activity (bảng Interfaces của 03-design). */
@RestController
@RequestMapping("/api/trips/{tripId}/itinerary")
public class ItineraryController {
  private final ItineraryFacade itineraries;

  public ItineraryController(ItineraryFacade itineraries) {
    this.itineraries = itineraries;
  }

  @GetMapping
  ResponseEntity<ItineraryResponse> view(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId) {
    return withEtag(HttpStatus.OK, itineraries.view(TripController.user(jwt), tripId));
  }

  @PostMapping("/activities")
  ResponseEntity<ItineraryResponse> add(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @RequestBody ActivityRequest request) {
    return withEtag(
        HttpStatus.CREATED,
        itineraries.add(TripController.user(jwt), tripId, Revisions.expected(ifMatch), request));
  }

  @PatchMapping("/activities/{activityId}")
  ResponseEntity<ItineraryResponse> update(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @PathVariable UUID activityId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @RequestBody JsonNode body) {
    return withEtag(
        HttpStatus.OK,
        itineraries.update(
            TripController.user(jwt), tripId, activityId, Revisions.expected(ifMatch), body));
  }

  @DeleteMapping("/activities/{activityId}")
  ResponseEntity<ItineraryResponse> remove(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @PathVariable UUID activityId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
    return withEtag(
        HttpStatus.OK,
        itineraries.remove(
            TripController.user(jwt), tripId, activityId, Revisions.expected(ifMatch)));
  }

  private static ResponseEntity<ItineraryResponse> withEtag(
      HttpStatus status, ItineraryResponse body) {
    return ResponseEntity.status(status)
        .header(HttpHeaders.ETAG, Revisions.etag(body.revision()))
        .body(body);
  }
}
