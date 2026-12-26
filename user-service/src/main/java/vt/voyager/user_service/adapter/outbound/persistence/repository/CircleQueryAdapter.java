package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.application.port.outbound.CircleQueryPort;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class CircleQueryAdapter implements CircleQueryPort {
  private final NamedParameterJdbcTemplate jdbc;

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
}
