package vt.voyager.trip_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.StaleRevisionException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.Photo;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripExtras;
import vt.voyager.trip_service.domain.value.TripGoal;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripPage;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripStatus;
import vt.voyager.trip_service.domain.value.TripSummary;
import vt.voyager.trip_service.domain.value.TripTab;

@Repository
public class JdbcTripRepository implements TripRepository {
  /** Ảnh bìa (FR-017): ảnh của Place Activity đầu tiên có ảnh, Unscheduled xét sau cùng. */
  private static final String COVER =
      """
      (select a.place_photo::text from itinerary_activities a
        where a.trip_id = t.id and a.place_photo is not null
        order by a.day_index nulls last, a.position limit 1)""";

  private final JdbcClient jdbc;
  private final JsonMapper json;

  public JdbcTripRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void create(Trip trip) {
    var d = trip.details();
    jdbc.sql(
            """
            insert into trips (id, name, description, start_date, end_date, travelers, budget_vnd,
              goals, goal_note, status, revision, created_by, created_at, updated_at)
            values (:id, :name, :description, :start, :end, :travelers, :budget,
              cast(:goals as text[]), :goalNote, :status, :revision, :createdBy, :createdAt, :createdAt)
            """)
        .param("id", trip.id())
        .param("name", d.name())
        .param("description", d.description())
        .param("start", d.startDate())
        .param("end", d.endDate())
        .param("travelers", d.travelers())
        .param("budget", d.budgetVnd())
        .param("goals", SqlArrays.literal(d.goals()))
        .param("goalNote", d.goalNote())
        .param("status", trip.status().name())
        .param("revision", trip.revision())
        .param("createdBy", trip.createdBy())
        .param("createdAt", OffsetDateTime.ofInstant(trip.createdAt(), ZoneOffset.UTC))
        .update();
    insertDestinations(trip.id(), trip.destinations());
    for (TripMember m : trip.members()) {
      jdbc.sql(
              "insert into trip_members (trip_id, user_id, role, joined_at) values (?, ?, ?, ?)")
          .params(trip.id(), m.userId(), m.role().name(), OffsetDateTime.ofInstant(m.joinedAt(), ZoneOffset.UTC))
          .update();
    }
  }

  void insertDestinations(UUID tripId, List<DestinationRef> destinations) {
    for (int i = 0; i < destinations.size(); i++) {
      var dest = destinations.get(i);
      jdbc.sql(
              "insert into trip_destinations (trip_id, position, kind, code, name) values (?, ?, ?, ?, ?)")
          .params(tripId, i, dest.kind().name(), dest.code(), dest.name())
          .update();
    }
  }

  @Override
  public void save(Trip trip, Instant now) {
    var d = trip.details();
    int updated =
        jdbc.sql(
                """
                update trips set name = :name, description = :description, start_date = :start,
                  end_date = :end, travelers = :travelers, budget_vnd = :budget,
                  goals = cast(:goals as text[]), goal_note = :goalNote, status = :status,
                  revision = revision + 1, updated_at = :now
                where id = :id and revision = :revision
                """)
            .param("name", d.name())
            .param("description", d.description())
            .param("start", d.startDate())
            .param("end", d.endDate())
            .param("travelers", d.travelers())
            .param("budget", d.budgetVnd())
            .param("goals", SqlArrays.literal(d.goals()))
            .param("goalNote", d.goalNote())
            .param("status", trip.status().name())
            .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
            .param("id", trip.id())
            .param("revision", trip.revision())
            .update();
    if (updated == 0) {
      throw stale(trip.id());
    }
    jdbc.sql("delete from trip_destinations where trip_id = ?").param(trip.id()).update();
    insertDestinations(trip.id(), trip.destinations());
  }

  @Override
  public void delete(Trip trip) {
    int deleted =
        jdbc.sql("delete from trips where id = ? and revision = ?")
            .params(trip.id(), trip.revision())
            .update();
    if (deleted == 0) {
      throw stale(trip.id());
    }
  }

  /** Revision đã đổi (hoặc Trip vừa bị xoá) giữa lúc đọc và lúc ghi. */
  private RuntimeException stale(UUID id) {
    return jdbc.sql("select revision from trips where id = ?")
        .param(id)
        .query(Long.class)
        .optional()
        .<RuntimeException>map(StaleRevisionException::new)
        .orElseGet(TripNotFoundException::new);
  }

  @Override
  public boolean hasScheduledActivity(UUID tripId) {
    return jdbc.sql(
            "select exists (select 1 from itinerary_activities where trip_id = ? and day_index is not null)")
        .param(tripId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public int startTrips(LocalDate today, Instant now) {
    return jdbc.sql(
            """
            update trips set status = 'IN_PROGRESS', revision = revision + 1, updated_at = :now
            where status = 'CONFIRMED' and start_date <= :today and end_date >= :today
            """)
        .param("today", today)
        .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
        .update();
  }

  @Override
  public int completeTrips(LocalDate today, Instant now) {
    return jdbc.sql(
            """
            update trips set status = 'COMPLETED', revision = revision + 1, updated_at = :now
            where status in ('CONFIRMED', 'IN_PROGRESS') and end_date < :today
            """)
        .param("today", today)
        .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<Trip> find(UUID id) {
    return jdbc.sql("select * from trips where id = ?")
        .param(id)
        .query(
            (rs, n) ->
                Trip.restore(
                    id,
                    details(rs),
                    TripStatus.valueOf(rs.getString("status")),
                    rs.getLong("revision"),
                    destinations(List.of(id)).getOrDefault(id, List.of()),
                    members(id),
                    rs.getObject("created_by", UUID.class),
                    instant(rs, "created_at"),
                    instant(rs, "updated_at")))
        .optional();
  }

  @Override
  public TripPage listFor(UUID user, TripTab tab, int page, int size) {
    String statuses = SqlArrays.literal(tab.statuses());
    long total =
        jdbc.sql(
                """
                select count(*) from trips t join trip_members m on m.trip_id = t.id
                where m.user_id = :user and t.status = any (cast(:statuses as text[]))
                """)
            .param("user", user)
            .param("statuses", statuses)
            .query(Long.class)
            .single();
    var rows =
        jdbc.sql(
                """
                select t.id, t.name, t.status, t.start_date, t.end_date, t.budget_vnd, t.updated_at,
                  m.role as my_role,
                  (select count(*) from itinerary_activities a where a.trip_id = t.id) as activity_count,
                """
                    + COVER
                    + """
                 as cover
                from trips t join trip_members m on m.trip_id = t.id
                where m.user_id = :user and t.status = any (cast(:statuses as text[]))
                order by t.updated_at desc, t.id
                limit :size offset :offset
                """)
            .param("user", user)
            .param("statuses", statuses)
            .param("size", size)
            .param("offset", (long) page * size)
            .query((rs, n) -> new Row(rs.getObject("id", UUID.class), summaryParts(rs)))
            .list();
    var destinations = destinations(rows.stream().map(Row::id).toList());
    var items = new ArrayList<TripSummary>();
    for (Row row : rows) {
      var p = row.parts();
      items.add(
          new TripSummary(
              row.id(),
              p.name(),
              p.status(),
              p.start(),
              p.end(),
              destinations.getOrDefault(row.id(), List.of()),
              p.activityCount(),
              p.budget(),
              p.role(),
              p.cover(),
              p.updatedAt()));
    }
    return new TripPage(items, page, size, total);
  }

  @Override
  public TripExtras extras(UUID tripId) {
    return jdbc.sql(
            "select (select count(*) from itinerary_activities a where a.trip_id = t.id) as n, "
                + COVER
                + " as cover from trips t where t.id = ?")
        .param(tripId)
        .query((rs, i) -> new TripExtras(rs.getInt("n"), photo(rs.getString("cover"))))
        .optional()
        .orElse(new TripExtras(0, null));
  }

  private record Row(UUID id, Parts parts) {}

  private record Parts(
      String name,
      TripStatus status,
      LocalDate start,
      LocalDate end,
      Long budget,
      Instant updatedAt,
      TripRole role,
      int activityCount,
      Photo cover) {}

  private Parts summaryParts(ResultSet rs) throws SQLException {
    return new Parts(
        rs.getString("name"),
        TripStatus.valueOf(rs.getString("status")),
        rs.getObject("start_date", LocalDate.class),
        rs.getObject("end_date", LocalDate.class),
        (Long) rs.getObject("budget_vnd"),
        instant(rs, "updated_at"),
        TripRole.valueOf(rs.getString("my_role")),
        rs.getInt("activity_count"),
        photo(rs.getString("cover")));
  }

  Photo photo(String text) {
    return text == null ? null : json.readValue(text, Photo.class);
  }

  private static TripDetails details(ResultSet rs) throws SQLException {
    var goals = SqlArrays.read(rs.getArray("goals")).stream().map(TripGoal::valueOf).toList();
    return new TripDetails(
        rs.getString("name"),
        rs.getString("description"),
        rs.getObject("start_date", LocalDate.class),
        rs.getObject("end_date", LocalDate.class),
        rs.getInt("travelers"),
        (Long) rs.getObject("budget_vnd"),
        java.util.EnumSet.copyOf(
            goals.isEmpty() ? java.util.EnumSet.noneOf(TripGoal.class) : goals),
        rs.getString("goal_note"));
  }

  Map<UUID, List<DestinationRef>> destinations(Collection<UUID> tripIds) {
    var out = new LinkedHashMap<UUID, List<DestinationRef>>();
    if (tripIds.isEmpty()) {
      return out;
    }
    jdbc.sql(
            """
            select trip_id, kind, code, name from trip_destinations
            where trip_id = any (cast(:ids as uuid[])) order by trip_id, position
            """)
        .param("ids", SqlArrays.literal(tripIds))
        .query(
            rs -> {
              out.computeIfAbsent(rs.getObject("trip_id", UUID.class), k -> new ArrayList<>())
                  .add(
                      new DestinationRef(
                          DestinationKind.valueOf(rs.getString("kind")),
                          rs.getString("code"),
                          rs.getString("name")));
            });
    return out;
  }

  List<TripMember> members(UUID tripId) {
    return jdbc.sql(
            """
            select user_id, role, joined_at from trip_members where trip_id = ?
            order by case role when 'OWNER' then 0 when 'EDITOR' then 1 else 2 end, joined_at, user_id
            """)
        .param(tripId)
        .query(
            (rs, n) ->
                new TripMember(
                    rs.getObject("user_id", UUID.class),
                    TripRole.valueOf(rs.getString("role")),
                    instant(rs, "joined_at")))
        .list();
  }

  static Instant instant(ResultSet rs, String column) throws SQLException {
    var value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}
