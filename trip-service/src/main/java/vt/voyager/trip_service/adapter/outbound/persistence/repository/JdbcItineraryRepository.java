package vt.voyager.trip_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.trip_service.adapter.outbound.persistence.converter.OpeningHoursJson;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.repository.ItineraryRepository;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.Photo;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * Lịch trình là các dòng {@code itinerary_activities} (ADR-027). Lưu bằng cách xoá rồi chèn lại
 * mọi dòng của Trip; unique {@code (trip_id, day_key, position)} kiểm lúc commit.
 */
@Repository
public class JdbcItineraryRepository implements ItineraryRepository {
  private final JdbcClient jdbc;
  private final JsonMapper json;

  public JdbcItineraryRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public Itinerary load(UUID tripId) {
    var activities =
        jdbc.sql(
                """
                select * from itinerary_activities where trip_id = ?
                order by day_index nulls first, position
                """)
            .param(tripId)
            .query((rs, i) -> activity(rs))
            .list();
    return Itinerary.restore(tripId, activities);
  }

  @Override
  public void save(Itinerary itinerary) {
    jdbc.sql("delete from itinerary_activities where trip_id = ?")
        .param(itinerary.tripId())
        .update();
    for (Activity a : itinerary.activities()) {
      var p = a.place();
      jdbc.sql(
              """
              insert into itinerary_activities (id, trip_id, day_index, position, kind, title,
                place_id, start_time, end_time, note, place_name, place_categories, place_lat,
                place_lng, place_opening, place_duration_min, place_photo, place_missing,
                place_refreshed_at)
              values (:id, :trip, :day, :position, :kind, :title, :placeId, :start, :end, :note,
                :name, cast(:categories as text[]), :lat, :lng, cast(:opening as jsonb), :duration,
                cast(:photo as jsonb), :missing, :refreshed)
              """)
          .param("id", a.id())
          .param("trip", itinerary.tripId())
          .param("day", a.dayIndex())
          .param("position", a.position())
          .param("kind", a.kind().name())
          .param("title", a.kind() == ActivityKind.CUSTOM ? a.title() : null)
          .param("placeId", p == null ? null : p.placeId())
          .param("start", a.startTime())
          .param("end", a.endTime())
          .param("note", a.note())
          .param("name", p == null ? null : p.name())
          .param("categories", p == null ? null : SqlArrays.literal(p.categories()))
          .param("lat", p == null ? null : p.latitude())
          .param("lng", p == null ? null : p.longitude())
          .param(
              "opening",
              p == null ? null : json.writeValueAsString(OpeningHoursJson.of(p.openingHours())))
          .param("duration", p == null ? null : p.suggestedDurationMinutes())
          .param("photo", p == null || p.photo() == null ? null : json.writeValueAsString(p.photo()))
          .param("missing", p != null && p.missing())
          .param(
              "refreshed",
              p == null || p.refreshedAt() == null
                  ? null
                  : OffsetDateTime.ofInstant(p.refreshedAt(), ZoneOffset.UTC))
          .update();
    }
  }

  private Activity activity(ResultSet rs) throws SQLException {
    var kind = ActivityKind.valueOf(rs.getString("kind"));
    return Activity.restore(
        rs.getObject("id", UUID.class),
        kind,
        rs.getString("title"),
        kind == ActivityKind.PLACE ? place(rs) : null,
        rs.getObject("day_index", Integer.class),
        rs.getInt("position"),
        rs.getObject("start_time", LocalTime.class),
        rs.getObject("end_time", LocalTime.class),
        rs.getString("note"));
  }

  private PlaceSnapshot place(ResultSet rs) throws SQLException {
    String opening = rs.getString("place_opening");
    String photo = rs.getString("place_photo");
    var refreshed = rs.getObject("place_refreshed_at", OffsetDateTime.class);
    return new PlaceSnapshot(
        rs.getObject("place_id", UUID.class),
        rs.getString("place_name"),
        SqlArrays.read(rs.getArray("place_categories")),
        rs.getObject("place_lat", Double.class),
        rs.getObject("place_lng", Double.class),
        opening == null ? null : json.readValue(opening, OpeningHoursJson.class).toDomain(),
        rs.getObject("place_duration_min", Integer.class),
        photo == null ? null : json.readValue(photo, Photo.class),
        rs.getBoolean("place_missing"),
        refreshed == null ? null : refreshed.toInstant());
  }
}
