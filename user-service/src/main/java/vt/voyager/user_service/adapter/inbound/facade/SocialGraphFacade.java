package vt.voyager.user_service.adapter.inbound.facade;

import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PeopleListResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.RelationshipResponse;
import vt.voyager.user_service.application.dto.ConnectionsQuery;
import vt.voyager.user_service.application.dto.FriendRequestsQuery;
import vt.voyager.user_service.application.dto.PeopleListResult;
import vt.voyager.user_service.application.port.inbound.SocialGraphPort;
import vt.voyager.user_service.domain.value.Connection;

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
  public PeopleListResponse requests(UUID me, String direction, int page, int size) {
    return toResponse(graph.requests(new FriendRequestsQuery(me, direction, page, size)));
  }

  @Transactional
  public void follow(UUID me, UUID other) {
    graph.follow(me, other);
  }

  @Transactional
  public void unfollow(UUID me, UUID other) {
    graph.unfollow(me, other);
  }

  @Transactional(readOnly = true)
  public PeopleListResponse connections(
      UUID viewer, UUID owner, String kind, int page, int size) {
    return toResponse(
        graph.connections(
            new ConnectionsQuery(
                viewer, owner, Connection.valueOf(kind.toUpperCase(Locale.ROOT)), page, size)));
  }

  @Transactional
  public void block(UUID me, UUID other) {
    graph.block(me, other);
  }

  @Transactional
  public void unblock(UUID me, UUID other) {
    graph.unblock(me, other);
  }

  @Transactional(readOnly = true)
  public PeopleListResponse blocked(UUID me, int page, int size) {
    return toResponse(graph.blocked(me, page, size));
  }

  private static PeopleListResponse toResponse(PeopleListResult found) {
    return new PeopleListResponse(
        found.items().stream().map(PublicProfileFacade::toPerson).toList(), found.total());
  }
}
