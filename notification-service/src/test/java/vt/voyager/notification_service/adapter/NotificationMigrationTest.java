package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import vt.voyager.notification_service.adapter.outbound.persistence.repository.NotificationRepositoryImpl;
import vt.voyager.notification_service.domain.aggregate.Notification;
import vt.voyager.notification_service.domain.value.UserId;

/** Chuông đã có ở V2 phải y như cũ sau khi lên V3. */
class NotificationMigrationTest extends ApiTestSupport {
  private static final String SCHEMA = "upgrade";

  @Test
  void theLinesOfTheThreeOldKindsStayTheSame() {
    var source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl() + (POSTGRES.getJdbcUrl().contains("?") ? "&" : "?")
                + "currentSchema=" + SCHEMA,
            POSTGRES.getUsername(),
            POSTGRES.getPassword());
    var jdbc = new JdbcTemplate(source);
    jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    var flyway = Flyway.configure().dataSource(source).schemas(SCHEMA);
    flyway.target("2").load().migrate();
    var me = UUID.randomUUID();
    var at = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    long request = line(jdbc, me, "FRIEND_REQUEST", "request:1", at, null);
    long accepted = line(jdbc, me, "FRIEND_ACCEPTED", "accepted:2", at, at);
    long oldGroup = line(jdbc, me, "NEW_FOLLOWERS", "followers:3", at, at);
    long group = line(jdbc, me, "NEW_FOLLOWERS", "followers:4", at, null);
    var one = UUID.randomUUID();
    var two = UUID.randomUUID();
    actor(jdbc, request, one, at);
    actor(jdbc, accepted, two, at);
    actor(jdbc, oldGroup, one, at);
    actor(jdbc, group, one, at);
    actor(jdbc, group, two, at.plusSeconds(1));

    Flyway.configure().dataSource(source).schemas(SCHEMA).load().migrate();

    var repository = new NotificationRepositoryImpl(new NamedParameterJdbcTemplate(source));
    List<Notification> bell = repository.page(new UserId(me), Long.MAX_VALUE, 10);
    assertThat(bell).extracting(Notification::id).containsExactly(group, oldGroup, accepted, request);
    assertThat(jdbc.queryForList("select position from notifications order by position desc", Long.class))
        .containsExactly(group, oldGroup, accepted, request);
    assertThat(bell).extracting(Notification::read).containsExactly(false, true, true, false);
    assertThat(bell).extracting(Notification::actorCount).containsExactly(2, 1, 1, 1);
    assertThat(bell.getFirst().actors()).containsExactly(new UserId(two), new UserId(one));
    // Nhóm chưa đọc cũ vẫn là nhóm nhận người theo dõi kế tiếp; nhóm đã đọc thì không.
    assertThat(
            jdbc.queryForList("select id from notifications where group_key is not null and read_at is null", Long.class))
        .containsExactly(group);
    jdbc.execute("drop schema " + SCHEMA + " cascade");
  }

  private static long line(
      JdbcTemplate jdbc, UUID me, String kind, String source, Instant at, Instant readAt) {
    return jdbc.queryForObject(
        "insert into notifications (recipient_id, kind, source_key, created_at, read_at)"
            + " values (?, ?, ?, ?, ?) returning id",
        Long.class,
        me,
        kind,
        source,
        Timestamp.from(at),
        readAt == null ? null : Timestamp.from(readAt));
  }

  private static void actor(JdbcTemplate jdbc, long line, UUID actor, Instant at) {
    jdbc.update("insert into notification_actors values (?, ?, ?)", line, actor, Timestamp.from(at));
  }
}
