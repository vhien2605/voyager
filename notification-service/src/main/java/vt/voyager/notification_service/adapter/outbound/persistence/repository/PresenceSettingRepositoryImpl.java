package vt.voyager.notification_service.adapter.outbound.persistence.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.notification_service.domain.repository.PresenceSettingRepository;
import vt.voyager.notification_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PresenceSettingRepositoryImpl implements PresenceSettingRepository {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public boolean visible(UserId user) {
    return hidden(List.of(user)).isEmpty();
  }

  @Override
  public Set<UserId> hidden(Collection<UserId> users) {
    if (users.isEmpty()) {
      return Set.of();
    }
    return jdbc
        .queryForList(
            "select user_id from notification_settings"
                + " where not online_visible and user_id in (:users)",
            Map.of("users", users.stream().map(UserId::value).toList()),
            UUID.class)
        .stream()
        .map(UserId::new)
        .collect(Collectors.toSet());
  }

  @Override
  public void save(UserId user, boolean visible) {
    // Một câu lệnh, không đọc trước: hai lần ghi cùng lúc không lỗi, lần sau thắng.
    jdbc.update(
        "insert into notification_settings values (:user, :visible)"
            + " on conflict (user_id) do update set online_visible = excluded.online_visible",
        Map.of("user", user.value(), "visible", visible));
  }
}
