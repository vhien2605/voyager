package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.PostCardFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.OriginalPostResponse;

/** API nội bộ cho messaging-service; quyền của service gọi nằm ở SecurityConfig. */
@RestController
@RequestMapping("/internal/posts")
@RequiredArgsConstructor
public class InternalPostController {
  private final PostCardFacade facade;

  @GetMapping("/{postId}/original")
  public OriginalPostResponse original(@PathVariable UUID postId, @RequestParam UUID viewerId) {
    return facade.original(viewerId, postId);
  }
}
