package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.AdminFacade;
import vt.voyager.user_service.adapter.inbound.facade.ProfileFacade;
import vt.voyager.user_service.adapter.inbound.restful.RealmRoles;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.ConsentRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.InterestsRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.InviteRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.PersonalizationRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.PreferenceRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.UpdateProfileRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.UsernameRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.VisibilityRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PreferenceResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ProfileResponse;

@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class ProfileController {
  private final ProfileFacade facade;
  private final AdminFacade administration;

  @GetMapping
  public ProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
    UUID userId = UUID.fromString(jwt.getSubject());
    String email = facade.syncMyEmail(userId, jwt.getClaimAsString("email"));
    var profile = facade.getMyProfile(userId, email, jwt.getClaimAsString("name"));
    // Sau khi hồ sơ chắc chắn đã có.
    administration.recordRoleLevel(userId, RealmRoles.of(jwt));
    return profile;
  }

  @PutMapping
  public ProfileResponse update(
      @AuthenticationPrincipal Jwt jwt, @RequestBody UpdateProfileRequest request) {
    return facade.updateMyProfile(UUID.fromString(jwt.getSubject()), request);
  }

  @PutMapping("/username")
  public ProfileResponse changeUsername(
      @AuthenticationPrincipal Jwt jwt, @RequestBody UsernameRequest request) {
    return facade.changeMyUsername(UUID.fromString(jwt.getSubject()), request.username());
  }

  @PutMapping("/visibility")
  public ProfileResponse changeVisibility(
      @AuthenticationPrincipal Jwt jwt, @RequestBody VisibilityRequest request) {
    return facade.changeMyVisibility(UUID.fromString(jwt.getSubject()), request.visibility());
  }

  @PutMapping("/consents/{dataGroup}")
  public Map<String, Boolean> putConsent(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable String dataGroup,
      @RequestBody ConsentRequest request) {
    return facade.putMyConsent(
        UUID.fromString(jwt.getSubject()), dataGroup, request.enabled());
  }

  @PutMapping("/preferences")
  public PreferenceResponse putPreferences(
      @AuthenticationPrincipal Jwt jwt, @RequestBody PreferenceRequest request) {
    return facade.putMyPreferences(UUID.fromString(jwt.getSubject()), request);
  }

  @PutMapping("/preferences/interests")
  public PreferenceResponse putInterests(
      @AuthenticationPrincipal Jwt jwt, @RequestBody InterestsRequest request) {
    return facade.putMyInterests(UUID.fromString(jwt.getSubject()), request.interests());
  }

  @PutMapping("/preferences/personalization")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void putPersonalization(
      @AuthenticationPrincipal Jwt jwt, @RequestBody PersonalizationRequest request) {
    facade.changeMyPersonalization(UUID.fromString(jwt.getSubject()), request.enabled());
  }

  @PutMapping("/preferences/invite")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void putInvite(
      @AuthenticationPrincipal Jwt jwt, @RequestBody InviteRequest request) {
    facade.dismissMyInvite(UUID.fromString(jwt.getSubject()), request.dismissed());
  }
}
