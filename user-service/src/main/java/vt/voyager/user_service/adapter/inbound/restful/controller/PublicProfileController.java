package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.PublicProfileFacade;
import vt.voyager.user_service.adapter.inbound.facade.SocialGraphFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.PeopleSearchRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PeopleListResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PeoplePageResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PublicProfileResponse;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class PublicProfileController {
  private final PublicProfileFacade facade;
  private final SocialGraphFacade graph;

  /** POST để từ khoá không nằm trên địa chỉ, không vào log. */
  @PostMapping("/search")
  public PeoplePageResponse search(
      @AuthenticationPrincipal Jwt jwt, @RequestBody PeopleSearchRequest request) {
    return facade.search(
        UUID.fromString(jwt.getSubject()),
        request.q(),
        request.page() == null ? 0 : request.page(),
        request.size() == null ? 20 : request.size());
  }

  @GetMapping("/{userId}")
  public PublicProfileResponse view(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return facade.view(UUID.fromString(jwt.getSubject()), userId);
  }

  @GetMapping("/{userId}/{kind:friends|followers|following}")
  public PeopleListResponse connections(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @PathVariable String kind,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return graph.connections(UUID.fromString(jwt.getSubject()), userId, kind, page, size);
  }

  @GetMapping("/by-username/{username}")
  public PublicProfileResponse viewByUsername(
      @AuthenticationPrincipal Jwt jwt, @PathVariable String username) {
    return facade.viewByUsername(UUID.fromString(jwt.getSubject()), username);
  }
}
