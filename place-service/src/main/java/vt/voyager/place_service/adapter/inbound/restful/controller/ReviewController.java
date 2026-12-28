package vt.voyager.place_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.HelpfulVoteFacade;
import vt.voyager.place_service.adapter.inbound.facade.ReviewFacade;
import vt.voyager.place_service.adapter.inbound.facade.ReviewModerationFacade;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.AiChoiceRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.CreateReviewRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.EditReviewRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.VoteRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.AuthorReviewPageResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.MineResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.MyReviewResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceRatingResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.ReviewPageResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.VoteResponse;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.value.PlaceId;

@RestController
@RequiredArgsConstructor
public class ReviewController {
  private static final Set<String> MODERATORS =
      Set.of("ROLE_MODERATOR", "ROLE_ADMIN", "ROLE_SUPER_ADMIN");

  private final ReviewFacade facade;
  private final HelpfulVoteFacade votes;
  private final ReviewModerationFacade moderation;

  /** Công khai, không đọc token. */
  @GetMapping("/api/places/{placeId}/rating")
  public PlaceRatingResponse rating(@PathVariable String placeId) {
    return facade.rating(PlaceId.parse(placeId));
  }

  /** Công khai, không đọc token. */
  @GetMapping("/api/places/{placeId}/reviews")
  public ReviewPageResponse publicList(
      @PathVariable String placeId, @RequestParam Map<String, String> params) {
    return facade.list(PlaceId.parse(placeId), params, null, false);
  }

  @GetMapping("/api/reviews")
  public ReviewPageResponse memberList(
      JwtAuthenticationToken authentication, @RequestParam Map<String, String> params) {
    var rest = new HashMap<>(params);
    String placeId = rest.remove("placeId");
    if (placeId == null) {
      throw new InvalidReviewException("placeId", "Thiếu placeId");
    }
    boolean moderator =
        authentication.getAuthorities().stream()
            .anyMatch(it -> MODERATORS.contains(it.getAuthority()));
    return facade.list(PlaceId.parse(placeId), rest, user(authentication.getToken()), moderator);
  }

  /** Tab Đánh giá ở hồ sơ. */
  @GetMapping(value = "/api/reviews", params = "authorId")
  public AuthorReviewPageResponse authorList(
      @AuthenticationPrincipal Jwt jwt, @RequestParam Map<String, String> params) {
    return facade.listByAuthor(params, user(jwt));
  }

  @PutMapping("/api/reviews/{reviewId}/vote")
  public VoteResponse vote(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID reviewId,
      @RequestBody VoteRequest request) {
    return votes.choose(user(jwt), reviewId, request.choice());
  }

  @DeleteMapping("/api/reviews/{reviewId}/vote")
  public VoteResponse clearVote(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID reviewId) {
    return votes.clear(user(jwt), reviewId);
  }

  @DeleteMapping("/api/moderation/reviews/{reviewId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID reviewId, @RequestParam long version) {
    moderation.remove(user(jwt), reviewId, version);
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
