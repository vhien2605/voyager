package vt.voyager.notification_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.notification_service.domain.repository.ActorMarkRepository;
import vt.voyager.notification_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ActorMarkRepositoryImpl implements ActorMarkRepository {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public boolean advance(String place, UserId actor, long revision, Instant at) {
    // Lost update: so và ghi trong một câu lệnh.
    return jdbc.update(
            "insert into actor_marks as m values (:place, :actor, :revision, :at)"
                + " on conflict (place, actor_id) do update"
                + " set revision = excluded.revision, marked_at = excluded.marked_at"
                + " where m.revision < excluded.revision",
            Map.of(
                "place", place,
                "actor", actor.value(),
                "revision", revision,
                "at", Timestamp.from(at)))
        == 1;
  }

  @Override
  public void markDeleted(Collection<UUID> causes, Instant at) {
    causes.forEach(
        cause ->
            jdbc.update(
                "insert into deleted_causes values (:cause, :at) on conflict do nothing",
                Map.of("cause", cause, "at", Timestamp.from(at))));
  }

  @Override
  public boolean isDeleted(UUID cause) {
    return jdbc.queryForObject(
        "select exists (select 1 from deleted_causes where cause = :cause)",
        Map.of("cause", cause),
        Boolean.class);
  }

  @Override
  public void purge(Instant before) {
    var limit = Map.of("before", Timestamp.from(before));
    jdbc.update("delete from actor_marks where marked_at < :before", limit);
    jdbc.update("delete from deleted_causes where deleted_at < :before", limit);
  }
}
