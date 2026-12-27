package vt.voyager.trip_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.trip_service.adapter.outbound.persistence.converter.SnapshotJson;
import vt.voyager.trip_service.domain.repository.VersionRepository;
import vt.voyager.trip_service.domain.value.ItinerarySnapshot;
import vt.voyager.trip_service.domain.value.ItineraryVersion;
import vt.voyager.trip_service.domain.value.VersionKind;

/** Bảng {@code itinerary_versions}; khoá {@code (trip_id, number)}. */
@Repository
public class JdbcVersionRepository implements VersionRepository {
  private final JdbcClient jdbc;
  private final JsonMapper json;

  public JdbcVersionRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public List<ItineraryVersion> list(UUID tripId) {
    return jdbc.sql(
            """
            select number, kind, note, created_by, created_at, activity_count
            from itinerary_versions where trip_id = ? order by number desc
            """)
        .param(tripId)
        .query((rs, i) -> version(rs))
        .list();
  }

  @Override
  public Optional<ItinerarySnapshot> snapshot(UUID tripId, int number) {
    return jdbc.sql(
            "select snapshot::text from itinerary_versions where trip_id = ? and number = ?")
        .param(tripId)
        .param(number)
        .query(String.class)
        .optional()
        .map(text -> SnapshotJson.read(json, text));
  }

  @Override
  public ItineraryVersion add(
      UUID tripId,
      VersionKind kind,
      String note,
      UUID by,
      Instant at,
      ItinerarySnapshot snapshot) {
    int number =
        jdbc.sql(
                "select coalesce(max(number), 0) + 1 from itinerary_versions where trip_id = ?")
            .param(tripId)
            .query(Integer.class)
            .single();
    jdbc.sql(
            """
            insert into itinerary_versions (trip_id, number, kind, note, created_by, created_at,
              activity_count, snapshot)
            values (:trip, :number, :kind, :note, :by, :at, :count, cast(:snapshot as jsonb))
            """)
        .param("trip", tripId)
        .param("number", number)
        .param("kind", kind.name())
        .param("note", note)
        .param("by", by)
        .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
        .param("count", snapshot.activityCount())
        .param("snapshot", SnapshotJson.write(json, snapshot))
        .update();
    jdbc.sql("delete from itinerary_versions where trip_id = ? and number <= ?")
        .param(tripId)
        .param(number - MAX_VERSIONS)
        .update();
    return new ItineraryVersion(number, kind, note, by, at, snapshot.activityCount());
  }

  private static ItineraryVersion version(ResultSet rs) throws SQLException {
    return new ItineraryVersion(
        rs.getInt("number"),
        VersionKind.valueOf(rs.getString("kind")),
        rs.getString("note"),
        rs.getObject("created_by", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getInt("activity_count"));
  }
}
