package vt.voyager.trip_service.adapter.inbound.restful.controller;

import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.trip_service.adapter.inbound.facade.TripFacade;
import vt.voyager.trip_service.adapter.inbound.restful.Revisions;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.DestinationsRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.StatusRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.TripPatchRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.TripRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripDetailResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripPageResponse;

/** Trip: tạo, xem, liệt kê (bảng Interfaces của 03-design). */
@RestController
@RequestMapping("/api/trips")
public class TripController {
  private final TripFacade trips;

  public TripController(TripFacade trips) {
    this.trips = trips;
  }

  static UUID user(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  @PostMapping
  ResponseEntity<TripDetailResponse> create(
      @AuthenticationPrincipal Jwt jwt, @RequestBody TripRequest request) {
    var trip = trips.create(user(jwt), request);
    return ResponseEntity.created(URI.create("/api/trips/" + trip.id()))
        .header(HttpHeaders.ETAG, Revisions.etag(trip.revision()))
        .body(trip);
  }

  /** FR-017: bản sao là Trip nháp mới của người gọi. */
  @PostMapping("/{tripId}/copy")
  ResponseEntity<TripDetailResponse> copy(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId) {
    var trip = trips.copy(user(jwt), tripId);
    return ResponseEntity.created(URI.create("/api/trips/" + trip.id()))
        .header(HttpHeaders.ETAG, Revisions.etag(trip.revision()))
        .body(trip);
  }

  @GetMapping
  TripPageResponse list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "ALL") String tab,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return trips.list(user(jwt), tab, page, size);
  }

  @GetMapping("/{tripId}")
  ResponseEntity<TripDetailResponse> get(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID tripId) {
    var trip = trips.get(user(jwt), tripId);
    return ResponseEntity.ok().header(HttpHeaders.ETAG, Revisions.etag(trip.revision())).body(trip);
  }

  @PatchMapping("/{tripId}")
  ResponseEntity<TripDetailResponse> update(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @RequestBody TripPatchRequest request) {
    return withEtag(trips.update(user(jwt), tripId, Revisions.expected(ifMatch), request));
  }

  @PutMapping("/{tripId}/destinations")
  ResponseEntity<TripDetailResponse> destinations(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @RequestBody DestinationsRequest request) {
    return withEtag(
        trips.replaceDestinations(user(jwt), tripId, Revisions.expected(ifMatch), request));
  }

  @PostMapping("/{tripId}/status")
  ResponseEntity<TripDetailResponse> status(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @RequestBody StatusRequest request) {
    return withEtag(trips.changeStatus(user(jwt), tripId, Revisions.expected(ifMatch), request));
  }

  @DeleteMapping("/{tripId}")
  ResponseEntity<Void> delete(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID tripId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
    trips.delete(user(jwt), tripId, Revisions.expected(ifMatch));
    return ResponseEntity.noContent().build();
  }

  private static ResponseEntity<TripDetailResponse> withEtag(TripDetailResponse trip) {
    return ResponseEntity.ok().header(HttpHeaders.ETAG, Revisions.etag(trip.revision())).body(trip);
  }
}
