package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.FriendRequestsResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.RelationshipResponse;
import vt.voyager.user_service.application.dto.FriendRequestsQuery;
import vt.voyager.user_service.application.port.inbound.SocialGraphPort;

@Component
@RequiredArgsConstructor
public class SocialGraphFacade {
  private final SocialGraphPort graph;

  @Transactional
  public RelationshipResponse invite(UUID me, UUID other) {
    return new RelationshipResponse(graph.invite(me, other));
  }

  @Transactional
  public RelationshipResponse accept(UUID me, UUID sender) {
    graph.accept(me, sender);
    return new RelationshipResponse("FRIENDS");
  }

  @Transactional
  public void removeRequest(UUID me, UUID other) {
    graph.removeRequest(me, other);
  }

  @Transactional
  public void unfriend(UUID me, UUID other) {
    graph.unfriend(me, other);
  }

  @Transactional(readOnly = true)
  public FriendRequestsResponse requests(UUID me, String direction, int page, int size) {
    var found = graph.requests(new FriendRequestsQuery(me, direction, page, size));
    return new FriendRequestsResponse(
        found.items().stream().map(PublicProfileFacade::toPerson).toList(), found.total());
  }
}
