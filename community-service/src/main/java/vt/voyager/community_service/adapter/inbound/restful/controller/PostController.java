package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.PostFacade;
import vt.voyager.community_service.adapter.inbound.restful.Moderators;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostController {
  private final PostFacade facade;

  @GetMapping("/{id}")
  public PostResponse get(
      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, @PathVariable UUID id) {
    return facade.get(UUID.fromString(jwt.getSubject()), Moderators.includes(request), id);
  }
}
