package vt.voyager.place_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.ReviewFacade;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.AiChoiceRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.CreateReviewRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.EditReviewRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.MineResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.MyReviewResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceRatingResponse;
import vt.voyager.place_service.domain.value.PlaceId;

@RestController
@RequiredArgsConstructor
public class ReviewController {
  private final ReviewFacade facade;

  /** Công khai, không đọc token. */
  @GetMapping("/api/places/{placeId}/rating")
  public PlaceRatingResponse rating(@PathVariable String placeId) {
    return facade.rating(PlaceId.parse(placeId));
  }

  @PostMapping("/api/reviews")
  public ResponseEntity<MyReviewResponse> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateReviewRequest request) {
    var posted = facade.create(user(jwt), request);
    return ResponseEntity.status(posted.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(posted.review());
  }

  @PutMapping("/api/reviews/{reviewId}")
  public MyReviewResponse edit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID reviewId,
      @Valid @RequestBody EditReviewRequest request) {
    return facade.edit(user(jwt), reviewId, request);
  }

  @PutMapping("/api/reviews/{reviewId}/ai-choice")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void chooseAi(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID reviewId,
      @RequestBody AiChoiceRequest request) {
    facade.chooseAi(user(jwt), reviewId, request);
  }

  @DeleteMapping("/api/reviews/{reviewId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID reviewId) {
    facade.delete(user(jwt), reviewId);
  }

  @GetMapping("/api/reviews/mine")
  public MineResponse mine(@AuthenticationPrincipal Jwt jwt, @RequestParam String placeId) {
    return facade.mine(user(jwt), PlaceId.parse(placeId));
  }

  private static UUID user(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
