package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.domain.aggregate.Friendship;
import vt.voyager.user_service.domain.repository.SocialGraphRepository;
import vt.voyager.user_service.domain.value.InvitationQuota;
import vt.voyager.user_service.domain.value.Messageable;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.UserId;

/** So sánh id để sắp cặp luôn làm trong SQL: Java so UUID theo số có dấu nên thứ tự khác. */
@Repository
@RequiredArgsConstructor
public class SocialGraphRepositoryImpl implements SocialGraphRepository {
  private static final String PAIR =
      " where user_low = least(:one::uuid, :other::uuid)"
          + " and user_high = greatest(:one::uuid, :other::uuid)";

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<Friendship> find(UserId one, UserId other) {
    return jdbc
        .query(
            "select request_id, requested_by, status from friendships" + PAIR,
            pair(one, other),
            (row, number) -> {
              var requester = new UserId(row.getObject("requested_by", UUID.class));
              return new Friendship(
                  row.getObject("request_id", UUID.class),
                  requester,
                  requester.equals(one) ? other : one,
                  "ACCEPTED".equals(row.getString("status")));
            })
        .stream()
        .findFirst();
  }

  @Override
  public List<Instant> lockSentSince(UserId sender, Instant since) {
    // NO KEY UPDATE: vẫn cho người khác thêm quan hệ trỏ tới người này (khoá ngoại).
    jdbc.queryForList(
        "select 1 from users where user_id = :user for no key update",
        Map.of("user", sender.value()));
    return jdbc.query(
        "select sent_at from friend_request_log"
            + " where sender_id = :user and sent_at > :since order by sent_at desc",
        Map.of("user", sender.value(), "since", Timestamp.from(since)),
        (row, number) -> row.getTimestamp("sent_at").toInstant());
  }

  @Override
  public void request(Friendship request, Instant at) {
    Map<String, Object> values =
        Map.of(
            "one", request.requester().value(),
            "other", request.addressee().value(),
            "request", request.requestId(),
            "at", Timestamp.from(at),
            "old", Timestamp.from(at.minus(InvitationQuota.KEEP_LOG)));
    jdbc.update(
        "insert into friendships"
            + " (user_low, user_high, status, requested_by, request_id, created_at)"
            + " values (least(:one::uuid, :other::uuid), greatest(:one::uuid, :other::uuid),"
            + " 'PENDING', :one, :request, :at)",
        values);
    jdbc.update("delete from friend_request_log where sender_id = :one and sent_at < :old", values);
    jdbc.update("insert into friend_request_log (sender_id, sent_at) values (:one, :at)", values);
  }

  @Override
  public void befriend(Friendship accepted, Instant at) {
    Map<String, Object> values =
        Map.of(
            "one", accepted.requester().value(),
            "other", accepted.addressee().value(),
            "at", Timestamp.from(at));
    // Ai đang đổi mức riêng tư thì chờ xong, để không bị gỡ mất Follow vừa thêm.
    jdbc.queryForList(
        "select 1 from users where user_id in (:one, :other) order by user_id for share", values);
    jdbc.update("update friendships set status = 'ACCEPTED', accepted_at = :at" + PAIR, values);
    jdbc.update(
        "insert into user_follows (follower_id, followee_id, created_at)"
            + " values (:one, :other, :at), (:other, :one, :at) on conflict do nothing",
        values);
  }

  @Override
  public void delete(Friendship friendship) {
    jdbc.update(
        "delete from friendships" + PAIR, pair(friendship.requester(), friendship.addressee()));
  }

  @Override
  public boolean follow(UserId follower, UserId followee, Instant at) {
    return jdbc.update(
            "insert into user_follows (follower_id, followee_id, created_at)"
                + " values (:one, :other, :at) on conflict do nothing",
            Map.of("one", follower.value(), "other", followee.value(), "at", Timestamp.from(at)))
        == 1;
  }

  @Override
  public void unfollow(UserId follower, UserId followee) {
    jdbc.update(
        "delete from user_follows where follower_id = :one and followee_id = :other",
        pair(follower, followee));
  }

  @Override
  public boolean block(UserId blocker, UserId blocked, Instant at) {
    return jdbc.update(
            "insert into user_blocks (blocker_id, blocked_id, created_at)"
                + " values (:one, :other, :at) on conflict do nothing",
            Map.of("one", blocker.value(), "other", blocked.value(), "at", Timestamp.from(at)))
        == 1;
  }

  @Override
  public void unblock(UserId blocker, UserId blocked) {
    jdbc.update(
        "delete from user_blocks where blocker_id = :one and blocked_id = :other",
        pair(blocker, blocked));
  }

  @Override
  public ProfileVisibility lockVisibility(UserId user) {
    return ProfileVisibility.valueOf(
        jdbc.queryForObject(
            "select visibility from users where user_id = :user for share",
            Map.of("user", user.value()),
            String.class));
  }

  @Override
  public void dropFollowersWhoAreNotFriends(UserId followee) {
    jdbc.update(
        "delete from user_follows w where w.followee_id = :user and not exists ("
            + "select 1 from friendships f where f.status = 'ACCEPTED'"
            + " and f.user_low = least(w.follower_id, w.followee_id)"
            + " and f.user_high = greatest(w.follower_id, w.followee_id))",
        Map.of("user", followee.value()));
  }

  @Override
  public List<UserId> friendsOf(UserId user) {
    return jdbc.query(
        "select u.user_id from users u join ("
            + "select user_high as friend from friendships"
            + " where user_low = :user and status = 'ACCEPTED'"
            + " union all select user_low from friendships"
            + " where user_high = :user and status = 'ACCEPTED') f on f.friend = u.user_id"
            + " where not u.locked",
        Map.of("user", user.value()),
        (row, number) -> new UserId(row.getObject("user_id", UUID.class)));
  }

  @Override
  public List<UserId> followedBy(UserId user, int limit) {
    return jdbc.query(
        "select w.followee_id from user_follows w"
            + " join users u on u.user_id = w.followee_id and not u.locked"
            + " where w.follower_id = :user"
            + " order by w.created_at desc, w.followee_id desc limit :limit",
        Map.of("user", user.value(), "limit", limit),
        (row, number) -> new UserId(row.getObject("followee_id", UUID.class)));
  }

  @Override
  public List<UserId> blockedEitherWay(UserId user) {
    return jdbc.query(
        "select blocked_id as other from user_blocks where blocker_id = :user"
            + " union select blocker_id from user_blocks where blocked_id = :user",
        Map.of("user", user.value()),
        (row, number) -> new UserId(row.getObject("other", UUID.class)));
  }

  @Override
  public List<Messageable> messageable(UserId user, Collection<UserId> others) {
    return jdbc.query(
        "select o.id,"
            + " exists (select 1 from friendships f"
            + " join users a on a.user_id = f.user_low and not a.locked"
            + " join users b on b.user_id = f.user_high and not b.locked"
            + " where f.status = 'ACCEPTED' and f.user_low = least(:user::uuid, o.id)"
            + " and f.user_high = greatest(:user::uuid, o.id)) as allowed,"
            + " exists (select 1 from user_blocks k"
            + " where k.blocker_id = :user and k.blocked_id = o.id) as blocked_by_me"
            + " from (select distinct id from unnest(array[ :others ]::uuid[]) as t (id)) o",
        Map.of("user", user.value(), "others", others.stream().map(UserId::value).toList()),
        (row, number) ->
            new Messageable(
                new UserId(row.getObject("id", UUID.class)),
                row.getBoolean("allowed"),
                row.getBoolean("blocked_by_me")));
  }

  @Override
  public void purgeSentLog(Instant before) {
    jdbc.update(
        "delete from friend_request_log where sent_at < :before",
        Map.of("before", Timestamp.from(before)));
  }

  @Override
  public void unfollowBothWays(UserId one, UserId other) {
    jdbc.update(
        "delete from user_follows where (follower_id = :one and followee_id = :other)"
            + " or (follower_id = :other and followee_id = :one)",
        pair(one, other));
  }

  private static Map<String, Object> pair(UserId one, UserId other) {
    return Map.of("one", one.value(), "other", other.value());
  }
}
