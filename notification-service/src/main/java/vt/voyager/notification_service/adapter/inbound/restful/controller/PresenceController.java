package vt.voyager.notification_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import vt.voyager.notification_service.adapter.inbound.facade.PresenceFacade;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.PresenceResponse;
import vt.voyager.notification_service.domain.exception.InvalidFieldException;

@RestController
@RequestMapping("/api/presence/me")
@RequiredArgsConstructor
public class PresenceController {
  private final PresenceFacade facade;

  @GetMapping
  public PresenceResponse get(@AuthenticationPrincipal Jwt jwt) {
    return new PresenceResponse(facade.visible(UUID.fromString(jwt.getSubject())));
  }

  /** Đọc JSON thô: chuỗi "true" hay số 1 không được tự đổi thành boolean. */
  @PutMapping
  public PresenceResponse put(@AuthenticationPrincipal Jwt jwt, @RequestBody JsonNode body) {
    var visible = body.path("visible");
    if (!visible.isBoolean()) {
      throw new InvalidFieldException("visible");
    }
    facade.changeVisibility(UUID.fromString(jwt.getSubject()), visible.booleanValue());
    return new PresenceResponse(visible.booleanValue());
  }
}
