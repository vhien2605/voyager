package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.PublicProfileFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PeoplePageResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PublicProfileResponse;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class PublicProfileController {
  private final PublicProfileFacade facade;

  @GetMapping
  public PeoplePageResponse search(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return facade.search(UUID.fromString(jwt.getSubject()), q, page, size);
  }

  @GetMapping("/{userId}")
  public PublicProfileResponse view(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return facade.view(UUID.fromString(jwt.getSubject()), userId);
  }

  @GetMapping("/by-username/{username}")
  public PublicProfileResponse viewByUsername(
      @AuthenticationPrincipal Jwt jwt, @PathVariable String username) {
    return facade.viewByUsername(UUID.fromString(jwt.getSubject()), username);
  }
}
