package vt.voyager.notification_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.notification_service.domain.aggregate.Notification;
import vt.voyager.notification_service.domain.repository.NotificationRepository;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class NotificationRepositoryImpl implements NotificationRepository {
  /** Đủ để hiện vài tên mà không kéo về hàng nghìn người theo dõi. */
  private static final int LOADED_ACTORS = 20;

  private final NamedParameterJdbcTemplate jdbc;

  private record Row(long id, NotificationKind kind, Instant createdAt, boolean read) {}

  @Override
  public void lockBells(UserId... owners) {
    // Luôn khoá theo một thứ tự, hai event ngược chiều không khoá chéo nhau.
    Stream.of(owners)
        .map(owner -> owner.value().toString())
        .sorted()
        .forEach(
            owner ->
                jdbc.query(
                    "select pg_advisory_xact_lock(hashtextextended(:owner, 1))",
                    Map.of("owner", owner),
                    row -> {}));
  }

  @Override
  public List<BellChange> add(
      UserId recipient, NotificationKind kind, String sourceKey, UserId actor, Instant at) {
    return jdbc
        .queryForList(
            "insert into notifications (recipient_id, kind, source_key, created_at)"
                + " values (:recipient, :kind, :source, :at) on conflict do nothing returning id",
            Map.of(
                "recipient", recipient.value(),
                "kind", kind.name(),
                "source", sourceKey,
                "at", Timestamp.from(at)),
            Long.class)
        .stream()
        .map(
            id -> {
              addActor(id, actor, at);
              return new BellChange(recipient, id, List.of());
            })
        .toList();
  }

  @Override
  public List<BellChange> addFollower(
      UserId recipient, UserId follower, UUID eventId, Instant at) {
    var open =
        jdbc.queryForList(
            "select id from notifications"
                + " where recipient_id = :recipient and kind = 'NEW_FOLLOWERS' and read_at is null",
            Map.of("recipient", recipient.value()),
            Long.class);
    if (open.isEmpty()) {
      return add(recipient, NotificationKind.NEW_FOLLOWERS, "followers:" + eventId, follower, at);
    }
    if (!addActor(open.getFirst(), follower, at)) {
      return List.of();
    }
    // Id mới: dòng lên đầu chuông, và "đọc tất cả tới id cũ" không đọc nhầm người vừa thêm.
    Long id =
        jdbc.queryForObject(
            "update notifications set created_at = greatest(created_at, :at),"
                + " id = nextval(pg_get_serial_sequence('notifications', 'id')) where id = :id"
                + " returning id",
            Map.of("id", open.getFirst(), "at", Timestamp.from(at)),
            Long.class);
    return List.of(new BellChange(recipient, id, List.of(open.getFirst())));
  }

  private boolean addActor(long id, UserId actor, Instant at) {
    return jdbc.update(
            "insert into notification_actors values (:id, :actor, :at) on conflict do nothing",
            Map.of("id", id, "actor", actor.value(), "at", Timestamp.from(at)))
        == 1;
  }

  @Override
  public List<BellChange> removeBySource(UserId recipient, String sourceKey) {
    var ids =
        jdbc.queryForList(
            "delete from notifications where recipient_id = :recipient and source_key = :source"
                + " returning id",
            Map.of("recipient", recipient.value(), "source", sourceKey),
            Long.class);
    return ids.isEmpty() ? List.of() : List.of(new BellChange(recipient, null, ids));
  }

  @Override
  public List<BellChange> removeBetween(UserId one, UserId other, Instant until) {
    Map<String, Object> pair =
        Map.of("one", one.value(), "other", other.value(), "until", Timestamp.from(until));
    // Người có chuông mất ít nhất một người gây ra việc, kèm các dòng mất hẳn.
    var changed = new HashMap<UserId, List<Long>>();
    jdbc.query(
        "delete from notification_actors a using notifications n"
            + " where n.id = a.notification_id and a.acted_at <= :until"
            + " and ((n.recipient_id = :one and a.actor_id = :other)"
            + " or (n.recipient_id = :other and a.actor_id = :one))"
            + " returning n.recipient_id",
        pair,
        row -> {
          changed.put(recipient(row), new ArrayList<>());
        });
    jdbc.query(
        "delete from notifications n where n.recipient_id in (:one, :other)"
            + " and not exists (select 1 from notification_actors a where a.notification_id = n.id)"
            + " returning n.recipient_id, n.id",
        pair,
        row -> {
          changed.computeIfAbsent(recipient(row), key -> new ArrayList<>()).add(row.getLong("id"));
        });
    return changed.entrySet().stream()
        .map(it -> new BellChange(it.getKey(), null, it.getValue()))
        .toList();
  }

  private static UserId recipient(ResultSet row) throws SQLException {
    return new UserId(row.getObject("recipient_id", UUID.class));
  }

  @Override
  public List<Notification> page(UserId recipient, long before, int limit) {
    return load(
        " and id < :before",
        Map.of("recipient", recipient.value(), "before", before, "limit", limit));
  }

  @Override
  public List<Notification> unread(UserId recipient, int limit) {
    return load(" and read_at is null", Map.of("recipient", recipient.value(), "limit", limit));
  }

  @Override
  public Optional<Notification> find(UserId recipient, long id) {
    return load(" and id = :id", Map.of("recipient", recipient.value(), "id", id, "limit", 1))
        .stream()
        .findFirst();
  }

  private List<Notification> load(String condition, Map<String, Object> values) {
    List<Row> rows =
        jdbc.query(
            "select id, kind, created_at, read_at is not null as read from notifications"
                + " where recipient_id = :recipient"
                + condition
                + " order by id desc limit :limit",
            values,
            (row, number) ->
                new Row(
                    row.getLong("id"),
                    NotificationKind.valueOf(row.getString("kind")),
                    row.getTimestamp("created_at").toInstant(),
                    row.getBoolean("read")));
    if (rows.isEmpty()) {
      return List.of();
    }
    var actors = new HashMap<Long, List<UserId>>();
    var totals = new HashMap<Long, Integer>();
    jdbc.query(
        "select * from (select notification_id, actor_id,"
            + " row_number() over latest as place,"
            + " count(*) over (partition by notification_id) as total"
            + " from notification_actors where notification_id in (:ids)"
            + " window latest as (partition by notification_id order by acted_at desc, actor_id)) a"
            + " where place <= :loaded order by notification_id, place",
        Map.of("ids", rows.stream().map(Row::id).toList(), "loaded", LOADED_ACTORS),
        row -> {
          long id = row.getLong("notification_id");
          actors
              .computeIfAbsent(id, key -> new ArrayList<>())
              .add(new UserId(row.getObject("actor_id", UUID.class)));
          totals.put(id, row.getInt("total"));
        });
    return rows.stream()
        .map(
            it ->
                new Notification(
                    it.id(),
                    it.kind(),
                    it.createdAt(),
                    it.read(),
                    actors.getOrDefault(it.id(), List.of()),
                    totals.getOrDefault(it.id(), 0)))
        .toList();
  }

  @Override
  public boolean markRead(UserId recipient, long id, Instant at) {
    return jdbc.update(
            "update notifications set read_at = coalesce(read_at, :at)"
                + " where recipient_id = :recipient and id = :id",
            Map.of("recipient", recipient.value(), "id", id, "at", Timestamp.from(at)))
        == 1;
  }

  @Override
  public void markReadUpTo(UserId recipient, long id, Instant at) {
    jdbc.update(
        "update notifications set read_at = :at"
            + " where recipient_id = :recipient and id <= :id and read_at is null",
        Map.of("recipient", recipient.value(), "id", id, "at", Timestamp.from(at)));
  }

  @Override
  public void purge(Instant before) {
    jdbc.update(
        "delete from notifications where created_at < :before",
        Map.of("before", Timestamp.from(before)));
  }
}
