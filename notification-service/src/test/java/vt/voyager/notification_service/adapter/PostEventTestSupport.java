package vt.voyager.notification_service.adapter;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Phát event bài viết như community-service (bảng event của 03-design) rồi đọc chuông qua API. */
abstract class PostEventTestSupport extends RealtimeTestSupport {
  static final String EXCHANGE = "voyager.community";
  static final String POST_QUEUE = "notification.post.q";

  @Autowired DataSource database;

  record Notice(UUID recipient, String reason) {}

  static Notice comment(Member to) {
    return new Notice(to.id(), "COMMENT");
  }

  static Notice reply(Member to) {
    return new Notice(to.id(), "REPLY");
  }

  static Notice mention(Member to) {
    return new Notice(to.id(), "MENTION");
  }

  static Event post(String type, Instant at, String payload) {
    return new Event(UUID.randomUUID(), type, at, "{" + payload + "}");
  }

  static Event reaction(
      UUID postId, UUID commentId, Member owner, UUID actor, boolean present, long revision,
      Instant at) {
    return post(
        "post.reaction.changed",
        at,
        "\"postId\":%s,\"commentId\":%s,\"ownerId\":%s,\"actorId\":%s,\"present\":%b,\"revision\":%d"
            .formatted(q(postId), q(commentId), q(owner.id()), q(actor), present, revision));
  }

  static Event commented(
      UUID postId, UUID commentId, UUID rootId, UUID actor, Instant at, Notice... notices) {
    var list =
        Stream.of(notices)
            .map(it -> "{\"recipientId\":%s,\"reason\":\"%s\"}".formatted(q(it.recipient()), it.reason()))
            .collect(Collectors.joining(","));
    return post(
        "post.comment.created",
        at,
        "\"postId\":%s,\"commentId\":%s,\"rootId\":%s,\"actorId\":%s,\"notices\":[%s]"
            .formatted(q(postId), q(commentId), q(rootId), q(actor), list));
  }

  static Event deleted(UUID postId, Instant at, UUID... comments) {
    return post(
        "post.comment.deleted",
        at,
        "\"postId\":%s,\"commentIds\":%s".formatted(q(postId), array(comments)));
  }

  static Event mentioned(UUID postId, UUID commentId, UUID actor, Instant at, Member... to) {
    return post(
        "post.mentioned",
        at,
        "\"postId\":%s,\"commentId\":%s,\"actorId\":%s,\"recipientIds\":%s"
            .formatted(
                q(postId), q(commentId), q(actor),
                array(Stream.of(to).map(Member::id).toArray(UUID[]::new))));
  }

  static Event contentRemoved(Member to, String kind, Instant contentAt, Instant at) {
    return post(
        "post.content.removed",
        at,
        "\"recipientId\":%s,\"contentKind\":\"%s\",\"contentId\":%s,\"contentAt\":\"%s\""
            .formatted(q(to.id()), kind, q(UUID.randomUUID()), contentAt));
  }

  static String q(UUID id) {
    return id == null ? "null" : "\"" + id + "\"";
  }

  private static String array(UUID... ids) {
    return Stream.of(ids).map(PostEventTestSupport::q).collect(Collectors.joining(",", "[", "]"));
  }

  /** Một người chỉ cần mã và tên để gây ra việc, không cần token. */
  UUID actor(String name) {
    var id = UUID.randomUUID();
    USERS.name(id, name);
    return id;
  }

  void publish(Event event) {
    var body =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\",\"payload\":%s}"
            .formatted(event.id(), event.type(), event.at(), event.payload());
    publishRaw(event.type(), body);
  }

  void publishRaw(String key, String body) {
    rabbit.send(
        EXCHANGE,
        key,
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }

  /** Phát rồi chờ mọi event khác nhau xử lý xong. */
  void happen(Event... events) {
    int before = processed();
    for (var event : events) {
      publish(event);
    }
    long distinct = Stream.of(events).map(Event::id).distinct().count();
    await(() -> processed() >= before + distinct && ready(POST_QUEUE) == 0);
  }

  static void awaitSlow(Duration limit, BooleanSupplier done) {
    var end = Instant.now().plus(limit);
    while (!done.getAsBoolean()) {
      if (Instant.now().isAfter(end)) {
        throw new AssertionError("chờ quá " + limit);
      }
      pause(100);
    }
  }

  static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Giữ khoá chuông của một người, để dừng event giữa chừng đúng chỗ cần. */
  Connection holdBell(Member owner) throws SQLException {
    var connection = database.getConnection();
    connection.setAutoCommit(false);
    try (var statement =
        connection.prepareStatement("select pg_advisory_xact_lock(hashtextextended(?, 1))")) {
      statement.setString(1, owner.id().toString());
      statement.execute();
    }
    return connection;
  }

  int waitingForLock() {
    return jdbc.queryForObject(
        "select count(*) from pg_stat_activity where wait_event_type = 'Lock'", Integer.class);
  }

  List<JsonNode> lines(Member me) {
    return items(bell(me, ""));
  }

  Map<String, JsonNode> byKind(Member me) {
    return lines(me).stream().collect(Collectors.toMap(it -> it.get("kind").asString(), it -> it));
  }

  static List<String> names(JsonNode line) {
    return Stream.iterate(0, i -> i < line.get("people").size(), i -> i + 1)
        .map(i -> line.get("people").get(i).get("displayName").asString())
        .toList();
  }

  void read(Member me, long id) {
    var answer = call("PUT", "/api/notifications/" + id + "/read", me.token());
    if (answer.statusCode() != 204) {
      throw new AssertionError("đọc dòng " + id + ": " + answer.statusCode());
    }
  }

  void readAll(Member me, long upTo) {
    var answer =
        send("PUT", "/api/notifications/read-all", me.token(), "{\"upTo\":" + upTo + "}");
    if (answer.statusCode() != 204) {
      throw new AssertionError("đọc tất cả: " + answer.statusCode());
    }
  }
}
