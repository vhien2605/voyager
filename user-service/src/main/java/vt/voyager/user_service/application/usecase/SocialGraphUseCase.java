package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.FriendRequestsQuery;
import vt.voyager.user_service.application.dto.ConnectionsQuery;
import vt.voyager.user_service.application.dto.PeopleListResult;
import vt.voyager.user_service.application.dto.PublicProfileResult;
import vt.voyager.user_service.application.port.inbound.SocialGraphPort;
import vt.voyager.user_service.domain.aggregate.Friendship;
import vt.voyager.user_service.domain.event.FriendAccepted;
import vt.voyager.user_service.domain.event.FriendRemoved;
import vt.voyager.user_service.domain.event.FriendRequestClosed;
import vt.voyager.user_service.domain.event.FriendRequested;
import vt.voyager.user_service.domain.event.UserBlocked;
import vt.voyager.user_service.domain.event.UserFollowed;
import vt.voyager.user_service.domain.exception.FriendRequestGoneException;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.NotFollowableException;
import vt.voyager.user_service.domain.exception.UserNotFoundException;
import vt.voyager.user_service.domain.port.EventPublisherPort;
import vt.voyager.user_service.domain.port.PairLockPort;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.domain.repository.SocialGraphRepository;
import vt.voyager.user_service.domain.value.InvitationQuota;
import vt.voyager.user_service.application.dto.PublicProfile;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.Relationship;
import vt.voyager.user_service.domain.value.UserId;

/** Mỗi thao tác ghi: khoá cặp, rồi mới đọc và quyết định. */
@RequiredArgsConstructor
public class SocialGraphUseCase implements SocialGraphPort {
  private static final int MAX_SIZE = 20;

  private final PairLockPort pairs;
  private final SocialGraphRepository graph;
  private final PublicProfileQueryPort people;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public String invite(UUID me, UUID other) {
    if (other == null || other.equals(me)) {
      throw new InvalidFieldException("userId");
    }
    var from = new UserId(me);
    var to = new UserId(other);
    pairs.lock(from, to);
    people.findById(from, to).orElseThrow(UserNotFoundException::new);
    Friendship existing = graph.find(from, to).orElse(null);
    if (existing == null) {
      request(from, to);
      return Relationship.OUTGOING.name();
    }
    if (existing.awaits(from)) {
      befriend(existing, from);
      return Relationship.FRIENDS.name();
    }
    return (existing.accepted() ? Relationship.FRIENDS : Relationship.OUTGOING).name();
  }

  @Override
  public void accept(UUID me, UUID sender) {
    var user = new UserId(me);
    var from = new UserId(sender);
    pairs.lock(user, from);
    people.findById(user, from).orElseThrow(FriendRequestGoneException::new);
    befriend(graph.find(user, from).orElseThrow(FriendRequestGoneException::new), user);
  }

  @Override
  public void removeRequest(UUID me, UUID other) {
    pairs.lock(new UserId(me), new UserId(other));
    graph
        .find(new UserId(me), new UserId(other))
        .filter(Friendship::pending)
        .ifPresent(
            request -> {
              graph.delete(request);
              events.publish(
                  new FriendRequestClosed(
                      request.requestId(),
                      request.requester().value(),
                      request.addressee().value()));
            });
  }

  @Override
  public void unfriend(UUID me, UUID other) {
    pairs.lock(new UserId(me), new UserId(other));
    graph
        .find(new UserId(me), new UserId(other))
        .filter(Friendship::accepted)
        .ifPresent(
            friendship -> {
              graph.delete(friendship);
              graph.unfollowBothWays(friendship.requester(), friendship.addressee());
              events.publish(new FriendRemoved(me, other));
            });
  }

  @Override
  public PeopleListResult requests(FriendRequestsQuery query) {
    Relationship direction =
        switch (query.direction()) {
          case "INCOMING" -> Relationship.INCOMING;
          case "OUTGOING" -> Relationship.OUTGOING;
          case null, default -> throw new InvalidFieldException("direction");
        };
    requirePage(query.page(), query.size());
    var user = new UserId(query.userId());
    return new PeopleListResult(
        people
            .requests(user, direction, (long) query.page() * query.size(), query.size())
            .stream()
            .map(PublicProfileResult::summary)
            .toList(),
        people.countRequests(user, direction));
  }

  @Override
  public void follow(UUID me, UUID other) {
    requireOther(me, other);
    var follower = new UserId(me);
    var followee = new UserId(other);
    pairs.lock(follower, followee);
    people.findById(follower, followee).orElseThrow(UserNotFoundException::new);
    ProfileVisibility level = graph.lockVisibility(followee);
    boolean friends = graph.find(follower, followee).filter(Friendship::accepted).isPresent();
    if (!level.followableBy(friends)) {
      throw new NotFollowableException();
    }
    if (graph.follow(follower, followee, clock.instant())) {
      events.publish(new UserFollowed(me, other));
    }
  }

  @Override
  public void unfollow(UUID me, UUID other) {
    requireOther(me, other);
    pairs.lock(new UserId(me), new UserId(other));
    graph.unfollow(new UserId(me), new UserId(other));
  }

  @Override
  public PeopleListResult connections(ConnectionsQuery query) {
    requirePage(query.page(), query.size());
    var viewer = new UserId(query.viewer());
    var owner = new UserId(query.owner());
    people
        .findById(viewer, owner)
        .filter(PublicProfile::detailsVisible)
        .orElseThrow(UserNotFoundException::new);
    return new PeopleListResult(
        people
            .connections(
                viewer, owner, query.kind(), (long) query.page() * query.size(), query.size())
            .stream()
            .map(PublicProfileResult::summary)
            .toList(),
        people.countConnections(viewer, owner, query.kind()));
  }

  @Override
  public void block(UUID me, UUID other) {
    requireOther(me, other);
    var blocker = new UserId(me);
    var blocked = new UserId(other);
    pairs.lock(blocker, blocked);
    // Không dùng findById: người đang chặn mình thì mình vẫn chặn lại được.
    // Không báo 404: người đang chặn mình vẫn trả 204, báo khác đi là lộ ra ai đang chặn.
    if (!people.exists(blocked)) {
      return;
    }
    if (graph.block(blocker, blocked, clock.instant())) {
      graph.find(blocker, blocked).ifPresent(graph::delete);
      graph.unfollowBothWays(blocker, blocked);
      events.publish(new UserBlocked(me, other));
    }
  }

  @Override
  public void unblock(UUID me, UUID other) {
    requireOther(me, other);
    pairs.lock(new UserId(me), new UserId(other));
    graph.unblock(new UserId(me), new UserId(other));
  }

  @Override
  public PeopleListResult blocked(UUID me, int page, int size) {
    requirePage(page, size);
    var blocker = new UserId(me);
    return new PeopleListResult(
        people.blockedBy(blocker, (long) page * size, size).stream()
            .map(PublicProfileResult::summary)
            .toList(),
        people.countBlockedBy(blocker));
  }

  private static void requireOther(UUID me, UUID other) {
    if (other.equals(me)) {
      throw new InvalidFieldException("userId");
    }
  }

  private static void requirePage(int page, int size) {
    if (page < 0) {
      throw new InvalidFieldException("page");
    }
    if (size < 1 || size > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
  }

  private void request(UserId from, UserId to) {
    Instant now = clock.instant();
    InvitationQuota.requireRoom(graph.lockSentSince(from, now.minus(InvitationQuota.WINDOW)));
    var request = Friendship.request(from, to);
    graph.request(request, now);
    events.publish(new FriendRequested(request.requestId(), from.value(), to.value()));
  }

  private void befriend(Friendship request, UserId accepter) {
    var accepted = request.acceptedBy(accepter);
    graph.befriend(accepted, clock.instant());
    events.publish(
        new FriendAccepted(
            accepted.requestId(), accepted.requester().value(), accepted.addressee().value()));
  }
}
