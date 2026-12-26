package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.SearchFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagSearchRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.PostSearchRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.HashtagsResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;

@RestController
@RequiredArgsConstructor
public class SearchController {
  private final SearchFacade facade;

  @PostMapping("/api/search/posts")
  public PostPageResponse posts(
      @AuthenticationPrincipal Jwt jwt, @RequestBody PostSearchRequest body) {
    return facade.posts(UUID.fromString(jwt.getSubject()), body);
  }

  @PostMapping("/api/search/hashtags")
  public HashtagsResponse hashtags(
      @AuthenticationPrincipal Jwt jwt, @RequestBody HashtagSearchRequest body) {
    return facade.suggest(UUID.fromString(jwt.getSubject()), body);
  }

  @GetMapping("/api/hashtags/trending")
  public HashtagsResponse trending() {
    return facade.trending();
  }
}
