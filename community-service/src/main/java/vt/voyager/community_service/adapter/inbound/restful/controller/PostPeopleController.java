package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.PostPeopleFacade;
import vt.voyager.community_service.adapter.inbound.restful.Moderators;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.PostPeopleRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PeopleResponse;

@RestController
@RequestMapping("/api/posts/{id}/people")
@RequiredArgsConstructor
public class PostPeopleController {
  private final PostPeopleFacade facade;

  // POST để chữ đang gõ không nằm trong URL và log.
  @PostMapping
  public PeopleResponse suggest(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestBody PostPeopleRequest body) {
    return facade.suggest(
        UUID.fromString(jwt.getSubject()), Moderators.includes(request), id, body.q());
  }
}
