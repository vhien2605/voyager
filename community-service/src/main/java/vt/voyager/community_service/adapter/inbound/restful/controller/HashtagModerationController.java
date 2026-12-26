package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.HashtagModerationFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagModerationRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.HashtagStatusResponse;

/** Role MODERATOR trở lên được kiểm ở {@code SecurityConfig}. Thẻ đi trong thân để không vào log. */
@RestController
@RequestMapping("/api/moderation/hashtags")
@RequiredArgsConstructor
public class HashtagModerationController {
  private final HashtagModerationFacade facade;

  @PostMapping("/hide")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void hide(
      @AuthenticationPrincipal Jwt jwt, @RequestBody HashtagModerationRequest body) {
    facade.hide(UUID.fromString(jwt.getSubject()), body.tag());
  }

  @PostMapping("/show")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void show(
      @AuthenticationPrincipal Jwt jwt, @RequestBody HashtagModerationRequest body) {
    facade.show(UUID.fromString(jwt.getSubject()), body.tag());
  }

  @PostMapping("/status")
  public HashtagStatusResponse status(@RequestBody HashtagModerationRequest body) {
    return facade.status(body.tag());
  }
}
