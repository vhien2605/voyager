package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.IndexSourceFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagActivityRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.PostCopiesRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.HashtagActivityResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostCopiesResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostCopyPageResponse;

/** API nội bộ cho recommend-service; quyền của service gọi nằm ở SecurityConfig. */
@RestController
@RequiredArgsConstructor
public class InternalIndexController {
  private final IndexSourceFacade facade;

  @PostMapping("/internal/posts/copies")
  public PostCopiesResponse copies(@RequestBody PostCopiesRequest body) {
    return facade.posts(body.ids());
  }

  @GetMapping("/internal/posts/copies")
  public PostCopyPageResponse pages(
      @RequestParam(required = false) UUID after, @RequestParam int limit) {
    return facade.postsAfter(after, limit);
  }

  @PostMapping("/internal/hashtags/activity")
  public HashtagActivityResponse hashtags(@RequestBody HashtagActivityRequest body) {
    return facade.hashtags(body);
  }
}
