package vt.voyager.notification_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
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
import vt.voyager.notification_service.domain.value.ContentKind;
import vt.voyager.notification_service.domain.value.Deed;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class NotificationRepositoryImpl implements NotificationRepository {
  /** Đủ để hiện vài tên mà không kéo về hàng nghìn người theo dõi. */
  private static final int LOADED_ACTORS = 20;

  private static final UUID NO_CAUSE = new UUID(0, 0);

  private final NamedParameterJdbcTemplate jdbc;

  private record Row(
      long id,
      long position,
      NotificationKind kind,
      Instant createdAt,
      boolean read,
      UUID postId,
      UUID commentId,
      ContentKind contentKind,
      Instant contentAt,
      UUID placeId,
      String placeName) {}

  /** id và position bằng nhau lúc mở dòng. */
  private static final String INSERT =
      "insert into notifications (id, position, recipient_id, kind, source_key, created_at,"
          + " group_key, post_id, comment_id, content_kind, content_at, place_id, place_name)"
          + " select next, next, :recipient, :kind, :source, cast(:at as timestamptz),"
          + " cast(:group as varchar), cast(:post as uuid), cast(:comment as uuid),"
          + " cast(:contentKind as varchar), cast(:contentAt as timestamptz),"
          + " cast(:place as uuid), cast(:placeName as text)"
          + " from (select nextval('notifications_id_seq') as next) s";

  /** Dòng bình luận và câu trả lời mở tới bình luận mới nhất còn trong dòng. */
  private static final String NEWEST_COMMENT =
      "comment_id = case when n.kind in ('POST_COMMENT', 'COMMENT_REPLY') then"
          + " (select a.cause from notification_actors a where a.notification_id = n.id"
          + " order by a.acted_at desc, a.cause desc limit 1) else n.comment_id end";

  @Override
  public void lockPost(UUID postId) {
    jdbc.query(
        "select pg_advisory_xact_lock(hashtextextended(:post, 2))",
        Map.of("post", postId.toString()),
        row -> {});
  }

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
    return insert(recipient, kind, sourceKey, at, Map.of(), " on conflict do nothing")
        .map(
            id -> {
              addActor(id, actor, NO_CAUSE, at);
              return List.of(new BellChange(recipient, id, List.of()));
            })
        .orElse(List.of());
  }

  @Override
  public List<BellChange> join(
      UserId recipient, Deed deed, String sourceKey, UserId actor, Instant at) {
    var columns = new HashMap<String, Object>();
    columns.put("group", deed.group());
    columns.put("post", deed.postId());
    columns.put("comment", deed.commentId());
    // Không trùng dòng: unique theo chỗ cho dòng chưa đọc, không "kiểm rồi mới thêm".
    var created =
        insert(
            recipient,
            deed.kind(),
            sourceKey,
            at,
            columns,
            " on conflict (recipient_id, group_key) where read_at is null do nothing");
    if (created.isPresent()) {
      addActor(created.get(), actor, deed.cause(), at);
      return List.of(new BellChange(recipient, created.get(), List.of()));
    }
    // Đang giữ khoá chuông nên dòng này không bị đọc hay xoá giữa chừng.
    long id =
        jdbc.queryForObject(
            "select id from notifications"
                + " where recipient_id = :recipient and group_key = :group and read_at is null",
            Map.of("recipient", recipient.value(), "group", deed.group()),
            Long.class);
    if (!addActor(id, actor, deed.cause(), at)) {
      return List.of();
    }
    // Đổi bằng SQL, không qua aggregate: dòng có thể 1.000 người, nạp rồi ghi lại đo mất 8,4 giây.
    jdbc.update(
        "update notifications n set position = nextval('notifications_id_seq'),"
            + " created_at = greatest(n.created_at, :at), "
            + NEWEST_COMMENT
            + " where n.id = :id",
        Map.of("id", id, "at", Timestamp.from(at)));
    // Người theo dõi mới vẫn báo như một việc mới.
    boolean merged = deed.kind() != NotificationKind.NEW_FOLLOWERS;
    return List.of(new BellChange(recipient, id, List.of(), merged));
  }

  @Override
  public List<BellChange> addContentRemoved(
      UserId recipient, ContentKind kind, Instant contentAt, String sourceKey, Instant at) {
    var columns = new HashMap<String, Object>();
    columns.put("contentKind", kind.name());
    columns.put("contentAt", Timestamp.from(contentAt));
    return insert(
            recipient,
            NotificationKind.CONTENT_REMOVED,
            sourceKey,
            at,
            columns,
            " on conflict do nothing")
        .map(id -> List.of(new BellChange(recipient, id, List.of())))
        .orElse(List.of());
  }

  @Override
  public List<BellChange> addReviewRemoved(
      UserId recipient,
      UUID placeId,
      String placeName,
      Instant reviewAt,
      String sourceKey,
      Instant at) {
    var columns = new HashMap<String, Object>();
    columns.put("contentKind", ContentKind.REVIEW.name());
    columns.put("contentAt", Timestamp.from(reviewAt));
    columns.put("place", placeId);
    columns.put("placeName", placeName);
    return insert(
            recipient,
            NotificationKind.REVIEW_REMOVED,
            sourceKey,
            at,
            columns,
            " on conflict do nothing")
        .map(id -> List.of(new BellChange(recipient, id, List.of())))
        .orElse(List.of());
  }

  private Optional<Long> insert(
      UserId recipient,
      NotificationKind kind,
      String sourceKey,
      Instant at,
      Map<String, Object> columns,
      String conflict) {
    var values = new HashMap<String, Object>();
    for (var name :
        List.of("group", "post", "comment", "contentKind", "contentAt", "place", "placeName")) {
      values.put(name, columns.get(name));
    }
    values.put("recipient", recipient.value());
    values.put("kind", kind.name());
    values.put("source", sourceKey);
    values.put("at", Timestamp.from(at));
    return jdbc.queryForList(INSERT + conflict + " returning id", values, Long.class).stream()
        .findFirst();
  }

  private boolean addActor(long id, UserId actor, UUID cause, Instant at) {
    return jdbc.update(
            "insert into notification_actors (notification_id, actor_id, acted_at, cause)"
                + " values (:id, :actor, :at, :cause) on conflict do nothing",
            Map.of("id", id, "actor", actor.value(), "at", Timestamp.from(at), "cause", cause))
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
  public List<BellChange> removeActor(UserId recipient, String group, UserId actor) {
    return removeActors(
        "n.recipient_id = :recipient and n.group_key = :group and a.actor_id = :actor",
        Map.of("recipient", recipient.value(), "group", group, "actor", actor.value()));
  }

  @Override
  public List<UserId> recipientsOf(Collection<UUID> causes) {
    return jdbc.query(
        "select distinct n.recipient_id from notifications n"
            + " join notification_actors a on a.notification_id = n.id where a.cause in (:causes)",
        Map.of("causes", causes),
        (row, number) -> recipient(row));
  }

  @Override
  public List<BellChange> removeCauses(Collection<UUID> causes) {
    return removeActors("a.cause in (:causes)", Map.of("causes", causes));
  }

  @Override
  public List<BellChange> removeBetween(
      UserId one, UserId other, Instant until, Instant postUntil) {
    return removeActors(
        "a.acted_at <= case when n.post_id is null then cast(:until as timestamptz)"
            + " else cast(:postUntil as timestamptz) end"
            + " and ((n.recipient_id = :one and a.actor_id = :other)"
            + " or (n.recipient_id = :other and a.actor_id = :one))",
        Map.of(
            "one", one.value(),
            "other", other.value(),
            "until", Timestamp.from(until),
            "postUntil", Timestamp.from(postUntil)));
  }

  /**
   * Rút người khỏi các dòng rồi dọn đúng các dòng đó: hết người thì xoá. Dòng báo nội dung bị gỡ
   * vốn không có người nên không bao giờ vào đây.
   */
  private List<BellChange> removeActors(String condition, Map<String, Object> values) {
    // Người có chuông mất ít nhất một người gây ra việc, kèm các dòng mất hẳn.
    var changed = new HashMap<UserId, List<Long>>();
    var lines = new HashSet<Long>();
    // Rút người bằng SQL, không qua aggregate, cùng lý do với lúc gộp người ở join.
    jdbc.query(
        "delete from notification_actors a using notifications n"
            + " where n.id = a.notification_id and "
            + condition
            + " returning n.recipient_id, n.id",
        values,
        row -> {
          changed.put(recipient(row), new ArrayList<>());
          lines.add(row.getLong("id"));
        });
    if (lines.isEmpty()) {
      return List.of();
    }
    jdbc.query(
        "delete from notifications n where n.id in (:ids)"
            + " and not exists (select 1 from notification_actors a where a.notification_id = n.id)"
            + " returning n.recipient_id, n.id",
        Map.of("ids", lines),
        row -> {
          changed.get(recipient(row)).add(row.getLong("id"));
        });
    jdbc.update(
        "update notifications n set " + NEWEST_COMMENT + " where n.id in (:ids)",
        Map.of("ids", lines));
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
        " and position < :before",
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
            "select id, position, kind, created_at, read_at is not null as read, post_id,"
                + " comment_id, content_kind, content_at, place_id, place_name from notifications"
                + " where recipient_id = :recipient"
                + condition
                + " order by position desc limit :limit",
            values,
            (row, number) -> {
              String contentKind = row.getString("content_kind");
              Timestamp contentAt = row.getTimestamp("content_at");
              return new Row(
                  row.getLong("id"),
                  row.getLong("position"),
                  NotificationKind.valueOf(row.getString("kind")),
                  row.getTimestamp("created_at").toInstant(),
                  row.getBoolean("read"),
                  row.getObject("post_id", UUID.class),
                  row.getObject("comment_id", UUID.class),
                  contentKind == null ? null : ContentKind.valueOf(contentKind),
                  contentAt == null ? null : contentAt.toInstant(),
                  row.getObject("place_id", UUID.class),
                  row.getString("place_name"));
            });
    if (rows.isEmpty()) {
      return List.of();
    }
    var actors = new HashMap<Long, List<UserId>>();
    var totals = new HashMap<Long, Integer>();
    // Một người làm nhiều việc trong một dòng chỉ tính một lần.
    jdbc.query(
        "select * from (select notification_id, actor_id,"
            + " row_number() over latest as place,"
            + " count(*) over (partition by notification_id) as total"
            + " from (select notification_id, actor_id, max(acted_at) as acted_at"
            + " from notification_actors where notification_id in (:ids)"
            + " group by notification_id, actor_id) p"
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
                    it.position(),
                    it.kind(),
                    it.createdAt(),
                    it.read(),
                    actors.getOrDefault(it.id(), List.of()),
                    totals.getOrDefault(it.id(), 0),
                    it.postId(),
                    it.commentId(),
                    it.contentKind(),
                    it.contentAt(),
                    it.placeId(),
                    it.placeName()))
        .toList();
  }

  @Override
  public boolean markRead(UserId recipient, long id, Instant at) {
    // Đánh dấu đọc (cả markReadUpTo) bằng SQL, cùng lý do với lúc gộp người ở join.
    return jdbc.update(
            "update notifications set read_at = coalesce(read_at, :at)"
                + " where recipient_id = :recipient and id = :id",
            Map.of("recipient", recipient.value(), "id", id, "at", Timestamp.from(at)))
        == 1;
  }

  @Override
  public void markReadUpTo(UserId recipient, long position, Instant at) {
    jdbc.update(
        "update notifications set read_at = :at"
            + " where recipient_id = :recipient and position <= :position and read_at is null",
        Map.of("recipient", recipient.value(), "position", position, "at", Timestamp.from(at)));
  }

  @Override
  public void purge(Instant before) {
    jdbc.update(
        "delete from notifications where created_at < :before",
        Map.of("before", Timestamp.from(before)));
  }
}
