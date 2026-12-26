package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.FeedFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.FeedResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;

@RestController
@RequiredArgsConstructor
public class FeedController {
  private final FeedFacade facade;

  @GetMapping("/api/feed")
  public FeedResponse feed(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.feed(UUID.fromString(jwt.getSubject()), cursor, size);
  }

  @GetMapping("/api/posts")
  public PostPageResponse ofAuthor(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam UUID authorId,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.ofAuthor(UUID.fromString(jwt.getSubject()), authorId, cursor, size);
  }
}
