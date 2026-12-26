package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.application.port.inbound.PostPort;

@Component
@RequiredArgsConstructor
public class PostFacade {
  private final PostPort posts;
  private final PostResponses responses;

  public PostResponse get(UUID me, boolean moderator, UUID postId) {
    return responses.of(posts.get(me, moderator, postId));
  }
}
