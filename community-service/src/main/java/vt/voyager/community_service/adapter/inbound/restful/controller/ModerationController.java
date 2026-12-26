package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.ModerationFacade;

/** Role MODERATOR trở lên được kiểm ở {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/moderation")
@RequiredArgsConstructor
public class ModerationController {
  private final ModerationFacade facade;

  @DeleteMapping("/posts/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void removePost(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    facade.removePost(UUID.fromString(jwt.getSubject()), id);
  }

  @DeleteMapping("/comments/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void removeComment(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    facade.removeComment(UUID.fromString(jwt.getSubject()), id);
  }
}
