package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.SocialGraphFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.FriendRequestRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PeopleListResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.RelationshipResponse;

@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class SocialGraphController {
  private final SocialGraphFacade facade;

  @PostMapping("/friend-requests")
  public RelationshipResponse invite(
      @AuthenticationPrincipal Jwt jwt, @RequestBody FriendRequestRequest request) {
    return facade.invite(me(jwt), request.userId());
  }

  @GetMapping("/friend-requests")
  public PeopleListResponse requests(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return facade.requests(me(jwt), direction, page, size);
  }

  @PostMapping("/friend-requests/{userId}/accept")
  public RelationshipResponse accept(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return facade.accept(me(jwt), userId);
  }

  @DeleteMapping("/friend-requests/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void removeRequest(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    facade.removeRequest(me(jwt), userId);
  }

  @DeleteMapping("/friends/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void unfriend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    facade.unfriend(me(jwt), userId);
  }

  @PutMapping("/following/{userId}")
  public void follow(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    facade.follow(me(jwt), userId);
  }

  @DeleteMapping("/following/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void unfollow(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    facade.unfollow(me(jwt), userId);
  }

  @GetMapping("/blocks")
  public PeopleListResponse blocked(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return facade.blocked(me(jwt), page, size);
  }

  @PutMapping("/blocks/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void block(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    facade.block(me(jwt), userId);
  }

  @DeleteMapping("/blocks/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void unblock(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    facade.unblock(me(jwt), userId);
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
