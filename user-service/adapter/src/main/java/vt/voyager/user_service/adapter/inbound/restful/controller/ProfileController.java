package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.ProfileFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ProfileResponse;

@RestController
@RequestMapping("/api/users/me")
public class ProfileController {
  private final ProfileFacade facade;

  public ProfileController(ProfileFacade facade) {
    this.facade = facade;
  }

  @GetMapping
  public ProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
    return facade.getMyProfile(
        UUID.fromString(jwt.getSubject()),
        jwt.getClaimAsString("email"),
        jwt.getClaimAsString("name"));
  }
}
