package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.domain.repository.UsernameRepository;
import vt.voyager.user_service.domain.value.OwnedUsername;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.domain.value.Username;

/** Viết bằng SQL vì việc giành tên phải nằm trong một câu lệnh. */
@Repository
@RequiredArgsConstructor
public class UsernameRepositoryImpl implements UsernameRepository {
  private static final String FIND =
      "select n.display, u.username_changed_at from users u join usernames n"
          + " on n.user_id = u.user_id and n.held_until is null where u.user_id = :user";

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<OwnedUsername> findByUser(UserId userId) {
    return jdbc
        .query(
            FIND,
            Map.of("user", userId.value()),
            (row, number) -> {
              Timestamp changed = row.getTimestamp("username_changed_at");
              return new OwnedUsername(
                  new Username(row.getString("display")),
                  changed == null ? null : changed.toInstant());
            })
        .stream()
        .findFirst();
  }

  @Override
  public Optional<OwnedUsername> lockByUser(UserId userId) {
    // Khoá trước, đọc sau: câu đọc thứ hai thấy tên mà giao dịch trước vừa ghi.
    jdbc.queryForList(
        "select 1 from users where user_id = :user for update", Map.of("user", userId.value()));
    return findByUser(userId);
  }

  @Override
  public boolean assign(UserId userId, Username username) {
    return jdbc.update(
            "insert into usernames (username_key, user_id, display) values (:key, :user, :display)"
                + " on conflict do nothing",
            Map.of("key", username.key(), "user", userId.value(), "display", username.value()))
        == 1;
  }

  @Override
  public void restyle(UserId userId, Username username) {
    jdbc.update(
        "update usernames set display = :display where username_key = :key and user_id = :user",
        Map.of("key", username.key(), "user", userId.value(), "display", username.value()));
  }

  @Override
  public boolean replace(
      UserId userId, Username current, Username wanted, Instant now, Instant heldUntil) {
    Map<String, Object> values =
        Map.of(
            "user", userId.value(),
            "old", current.key(),
            "new", wanted.key(),
            "display", wanted.value(),
            "now", Timestamp.from(now),
            "until", Timestamp.from(heldUntil),
            "both", List.of(current.key(), wanted.key()));
    // Hai người đổi chéo tên cho nhau: cùng thứ tự khoá thì không deadlock.
    jdbc.queryForList(
        "select 1 from usernames where username_key in (:both) order by username_key for update",
        values);
    jdbc.update("update usernames set held_until = :until where username_key = :old", values);
    int claimed =
        jdbc.update(
            "insert into usernames as n (username_key, user_id, display)"
                + " values (:new, :user, :display)"
                + " on conflict (username_key) do update"
                + " set user_id = excluded.user_id, display = excluded.display, held_until = null"
                + " where n.held_until <= :now"
                + " or (n.held_until is not null and n.user_id = excluded.user_id)",
            values);
    if (claimed == 0) {
      return false;
    }
    jdbc.update("update users set username_changed_at = :now where user_id = :user", values);
    return true;
  }
}
