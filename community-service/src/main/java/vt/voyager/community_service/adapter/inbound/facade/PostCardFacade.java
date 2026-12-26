package vt.voyager.community_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.OriginalPostResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostCardsResponse;
import vt.voyager.community_service.application.port.inbound.PostCardPort;

@Component
@RequiredArgsConstructor
public class PostCardFacade {
  private final PostCardPort posts;
  private final PostResponses responses;

  public PostCardsResponse cards(UUID me, boolean moderator, List<UUID> ids) {
    return new PostCardsResponse(
        posts.cards(me, moderator, ids).stream()
            .map(
                it ->
                    new PostCardsResponse.Card(
                        it.id(),
                        it.post() != null,
                        it.post() == null ? null : responses.of(it.post())))
            .toList());
  }

  public OriginalPostResponse original(UUID viewer, UUID postId) {
    return new OriginalPostResponse(posts.originalToSend(viewer, postId));
  }
}
