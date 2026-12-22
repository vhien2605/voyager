package vt.voyager.user_service.adapter.inbound.restful.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.SessionFacade;

@RestController
@RequiredArgsConstructor
public class SessionController {
  private final SessionFacade facade;

  @PostMapping("/api/users/me/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(@AuthenticationPrincipal Jwt jwt) {
    String sessionId = jwt.getClaimAsString("sid");
    if (sessionId != null) {
      facade.logout(sessionId);
    }
  }
}
