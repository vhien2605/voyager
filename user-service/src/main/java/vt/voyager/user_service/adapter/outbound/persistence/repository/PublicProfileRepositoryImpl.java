package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.domain.repository.PublicProfileRepository;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.PublicProfile;
import vt.voyager.user_service.domain.value.Relationship;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PublicProfileRepositoryImpl implements PublicProfileRepository {
  /** Cửa lọc duy nhất: người bị khoá không tồn tại với User khác. */
  private static final String VISIBLE =
      "select u.user_id, n.display, u.display_name, a.url512, a.url128, u.bio, u.location,"
          + " u.visibility, case when u.user_id = :viewer then 'SELF' else 'NONE' end relationship"
          + " from users u"
          + " join usernames n on n.user_id = u.user_id and n.held_until is null"
          + " left join user_avatars a on a.user_id = u.user_id"
          + " where not u.locked";

  private static final RowMapper<PublicProfile> PROFILE =
      (row, number) ->
          new PublicProfile(
              new UserId(row.getObject("user_id", UUID.class)),
              row.getString("display"),
              row.getString("display_name"),
              row.getString("url512"),
              row.getString("url128"),
              row.getString("bio"),
              row.getString("location"),
              ProfileVisibility.valueOf(row.getString("visibility")),
              Relationship.valueOf(row.getString("relationship")),
              false);

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<PublicProfile> findById(UserId viewer, UserId target) {
    return one(" and u.user_id = :target", viewer, target.value());
  }

  @Override
  public Optional<PublicProfile> findByUsername(UserId viewer, String key) {
    return one(" and n.username_key = :target", viewer, key);
  }

  private Optional<PublicProfile> one(String condition, UserId viewer, Object target) {
    return jdbc
        .query(
            VISIBLE + condition, Map.of("viewer", viewer.value(), "target", target), PROFILE)
        .stream()
        .findFirst();
  }
}
