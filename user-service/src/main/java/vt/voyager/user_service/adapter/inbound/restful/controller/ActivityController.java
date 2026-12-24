package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.ActivityFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ActivityPageResponse;

@RestController
@RequestMapping("/api/users/me/activities")
@RequiredArgsConstructor
public class ActivityController {
  private final ActivityFacade facade;

  @GetMapping
  public ActivityPageResponse list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return facade.myActivities(UUID.fromString(jwt.getSubject()), page, size);
  }
}
