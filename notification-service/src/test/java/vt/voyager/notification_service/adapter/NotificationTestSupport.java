package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Gửi event qua exchange thật như user-service rồi đọc chuông qua API. */
abstract class NotificationTestSupport extends ApiTestSupport {
  @Autowired JdbcTemplate jdbc;
  @Autowired RabbitTemplate rabbit;
  @Autowired StringRedisTemplate redis;
  @Autowired JsonMapper json;

  record Member(UUID id, String token) {}

  record Event(UUID id, String type, Instant at, String payload) {}

  @BeforeEach
  void emptyDatabase() {
    USERS.down = false;
    USERS.summaryDelayMillis = 0;
    jdbc.execute(
        "truncate inbox_messages, notifications, notification_actors, closed_requests, pair_cutoffs");
  }

  Member member(String name) {
    var id = UUID.randomUUID();
    USERS.name(id, name);
    return new Member(id, sessionToken(id, UUID.randomUUID().toString()));
  }

  static Event requested(UUID request, Member from, Member to, Instant at) {
    return friend("requested", request, from, to, at);
  }

  static Event closed(UUID request, Member from, Member to, Instant at) {
    return friend("request-closed", request, from, to, at);
  }

  static Event accepted(UUID request, Member from, Member to, Instant at) {
    return friend("accepted", request, from, to, at);
  }

  static Event followed(Member follower, Member followee, Instant at) {
    return new Event(
        UUID.randomUUID(),
        "social.user.followed",
        at,
        "{\"followerId\":\"%s\",\"followeeId\":\"%s\"}".formatted(follower.id(), followee.id()));
  }

  static Event blocked(Member blocker, Member blocked, Instant at) {
    return new Event(
        UUID.randomUUID(),
        "social.user.blocked",
        at,
        "{\"blockerId\":\"%s\",\"blockedId\":\"%s\"}".formatted(blocker.id(), blocked.id()));
  }

  static Event removed(Member one, Member other, Instant at) {
    return new Event(
        UUID.randomUUID(),
        "social.friend.removed",
        at,
        "{\"userA\":\"%s\",\"userB\":\"%s\"}".formatted(one.id(), other.id()));
  }

  private static Event friend(String kind, UUID request, Member from, Member to, Instant at) {
    return new Event(
        UUID.randomUUID(),
        "social.friend." + kind,
        at,
        "{\"requestId\":\"%s\",\"fromId\":\"%s\",\"toId\":\"%s\"}"
            .formatted(request, from.id(), to.id()));
  }

  void send(Event event) {
    sendRaw(
        event.type(),
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"occurredAt\":\"%s\",\"payload\":%s}"
            .formatted(event.id(), event.type(), event.at(), event.payload()));
  }

  void sendRaw(String type, String body) {
    rabbit.send(
        "voyager.user",
        type,
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }

  /** Gửi và chờ tới khi mọi event khác nhau đã xử lý xong, hàng đợi trống. */
  void deliver(Event... events) {
    int before = processed();
    for (var event : events) {
      send(event);
    }
    long distinct = java.util.Arrays.stream(events).map(Event::id).distinct().count();
    await(() -> ready("notification.q") == 0 && processed() >= before + distinct);
  }

  int processed() {
    return jdbc.queryForObject("select count(*) from inbox_messages", Integer.class);
  }

  int ready(String queue) {
    Integer count =
        rabbit.execute(channel -> (int) channel.messageCount(queue));
    return count == null ? 0 : count;
  }

  static void await(BooleanSupplier done) {
    var limit = Instant.now().plus(Duration.ofSeconds(15));
    while (!done.getAsBoolean()) {
      assertThat(Instant.now()).as("chờ quá 15 giây").isBefore(limit);
      try {
        Thread.sleep(20);
      } catch (InterruptedException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  JsonNode bell(Member me, String query) {
    HttpResponse<String> response = call("GET", "/api/notifications" + query, me.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body());
  }

  static List<JsonNode> items(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false).toList();
  }

  List<String> kinds(Member me) {
    return items(bell(me, "")).stream().map(it -> it.get("kind").asString()).toList();
  }

  int unread(Member me) {
    var response = call("GET", "/api/notifications/unread-count", me.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body()).get("count").asInt();
  }
}
