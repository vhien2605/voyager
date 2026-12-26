package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.PostCardFacade;
import vt.voyager.community_service.adapter.inbound.restful.Moderators;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostCardsResponse;

@RestController
@RequestMapping("/api/posts/cards")
@RequiredArgsConstructor
public class PostCardController {
  private final PostCardFacade facade;

  @GetMapping
  public PostCardsResponse cards(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @RequestParam List<UUID> ids) {
    return facade.cards(UUID.fromString(jwt.getSubject()), Moderators.includes(request), ids);
  }
}
