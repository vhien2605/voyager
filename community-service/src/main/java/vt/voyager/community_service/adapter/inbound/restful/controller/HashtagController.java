package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.HashtagFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagPostsRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;

@RestController
@RequiredArgsConstructor
public class HashtagController {
  private final HashtagFacade facade;

  @PostMapping("/api/hashtags/posts")
  public PostPageResponse posts(
      @AuthenticationPrincipal Jwt jwt, @RequestBody HashtagPostsRequest body) {
    return facade.posts(UUID.fromString(jwt.getSubject()), body);
  }
}
