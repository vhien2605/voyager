package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;

/** Đăng và sửa bài qua Saga: test đóng vai recommend-service trên RabbitMQ thật. */
abstract class PublishingTestSupport extends PostFileTestSupport {
  private static final String COMMANDS = "recommend.publishing.q";

  private String tap;
  private final List<JsonNode> seen = new ArrayList<>();
  private final List<JsonNode> commands = new ArrayList<>();

  PublishingTestSupport() {
    // Test tự trả lời lệnh lập chỉ mục.
    indexAnswers = false;
  }

  @BeforeEach
  void tapEvents() {
    tap = "test.publishing." + UUID.randomUUID();
    rabbit.execute(
        channel -> {
          channel.queueDeclare(tap, false, false, false, null);
          channel.queueBind(tap, "voyager.community", "#");
          return null;
        });
  }

  @AfterEach
  void untapEvents() {
    rabbit.execute(channel -> channel.queueDelete(tap));
  }

  /** Mọi event loại {@code type} của một bài từ đầu test, sau khi outbox đã trống. */
  List<JsonNode> events(String type, String post) {
    awaitOutbox();
    for (var message = rabbit.receive(tap); message != null; message = rabbit.receive(tap)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("type").asString().equals(type))
        .filter(it -> it.path("payload").path("postId").asString("").equals(post))
        .toList();
  }

  /** Lệnh lập chỉ mục mới nhất của bài, như recommend-service nhận. */
  JsonNode command(String post, long version) {
    var found = new JsonNode[1];
    await(
        () -> {
          for (var message = rabbit.receive(COMMANDS);
              message != null;
              message = rabbit.receive(COMMANDS)) {
            commands.add(json.readTree(message.getBody()).path("payload"));
          }
          found[0] =
              commands.stream()
                  .filter(it -> it.path("postId").asString().equals(post))
                  .filter(it -> it.path("version").asLong() == version)
                  .findFirst()
                  .orElse(null);
          return found[0] != null;
        });
    return found[0];
  }

  private void answer(String type, String payload) {
    String envelope =
        ("{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-26T00:00:00Z\",\"source\":\"recommend-service\","
                + "\"payload\":%s}")
            .formatted(UUID.randomUUID(), type, payload);
    rabbit.send("voyager.recommend", type, MessageBuilder.withBody(envelope.getBytes()).build());
  }

  void completed(String post, long version) {
    answer("post.index.completed", "{\"postId\":\"%s\",\"version\":%d}".formatted(post, version));
  }

  void rejected(String post, long version) {
    answer(
        "post.index.rejected",
        "{\"postId\":\"%s\",\"version\":%d,\"reason\":\"INDEX_FAILED\"}".formatted(post, version));
  }

  long versionWaiting(String post) {
    return jdbc.queryForObject(
        "select version from post_publishings where post_id = ?::uuid", Long.class, post);
  }

  /** {@code null} là không còn lượt nào. */
  String state(String post) {
    var rows =
        jdbc.queryForList(
            "select kind || '/' || state from post_publishings where post_id = ?::uuid",
            String.class,
            post);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  void awaitState(String post, String state) {
    await(() -> java.util.Objects.equals(state(post), state));
  }

  /** Trả "xong" cho lượt đang chờ và đợi community-service làm xong. */
  void index(String post) {
    completed(post, versionWaiting(post));
    awaitState(post, null);
  }

  void reject(String post) {
    var kind = state(post).split("/")[0];
    rejected(post, versionWaiting(post));
    awaitState(post, kind + "/FAILED");
  }

  /** Quá hạn 20 giây: chờ vòng quét thật. */
  void expire(String post) {
    var kind = state(post).split("/")[0];
    CLOCK.advance(Duration.ofSeconds(21));
    await(Duration.ofSeconds(30), () -> (kind + "/FAILED").equals(state(post)));
  }

  /** Ba người bạn được nhắc ở {@code @[1]}, {@code @[2]}, {@code @[3]}. */
  record Mentioned(Member stays, Member blocks, Member leaves) {
    List<Map<String, Object>> marks() {
      return List.of(mark(1, stays), mark(2, blocks), mark(3, leaves));
    }

    private static Map<String, Object> mark(int number, Member who) {
      return Map.of("number", number, "userId", who.id());
    }
  }

  Mentioned mentionedFriends(Member me) {
    var people = new Mentioned(member(), member(), member());
    for (var it : List.of(people.stays(), people.blocks(), people.leaves())) {
      USERS.name(it.id(), "Bạn");
      USERS.befriend(me.id(), it.id());
    }
    return people;
  }

  /** Một người chặn người đăng, một người thôi là bạn. */
  void fallOut(Member me, Mentioned people) {
    USERS.block(people.blocks().id(), me.id());
    USERS.unfriend(me.id(), people.leaves().id());
    redis.delete(redis.keys("community:*" + me.id() + "*"));
  }

  List<String> told(String post) {
    return events("post.mentioned", post).stream()
        .flatMap(it -> it.path("payload").path("recipientIds").valueStream())
        .map(JsonNode::asString)
        .toList();
  }

  static Map<String, Object> body(String text, String visibility) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientPostId", UUID.randomUUID());
    body.put("text", text);
    body.put("visibility", visibility);
    return body;
  }

  HttpResponse<String> create(Member me, Map<String, Object> body) {
    return send("POST", POSTS, me.token(), json.writeValueAsString(body));
  }

  String created(Member me, String text, String visibility) {
    var response = create(me, body(text, visibility));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return body(response).path("id").asString();
  }

  /** Bài đã vào chỉ mục. */
  String live(Member me, String text, String visibility) {
    var post = created(me, text, visibility);
    index(post);
    return post;
  }

  static Map<String, Object> change(long version, String text, String visibility) {
    var body = new LinkedHashMap<String, Object>();
    body.put("version", version);
    body.put("text", text);
    body.put("visibility", visibility);
    return body;
  }

  HttpResponse<String> edit(Member me, String post, Map<String, Object> body) {
    return send("PUT", POSTS + "/" + post, me.token(), json.writeValueAsString(body));
  }

  JsonNode edited(Member me, String post, Map<String, Object> body) {
    var response = edit(me, post, body);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response);
  }

  HttpResponse<String> retry(Member me, String post) {
    return call("POST", POSTS + "/" + post + "/publishing", me.token());
  }

  HttpResponse<String> discard(Member me, String post) {
    return call("DELETE", POSTS + "/" + post + "/publishing", me.token());
  }

  HttpResponse<String> narrow(Member me, String post, String visibility) {
    return send(
        "PUT",
        POSTS + "/" + post + "/visibility",
        me.token(),
        "{\"visibility\":\"" + visibility + "\"}");
  }

  JsonNode seen(Member me, String post) {
    var response = viewPost(me, post);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response);
  }

  HttpResponse<String> react(Member me, String post) {
    return send("PUT", POSTS + "/" + post + "/reaction", me.token(), "{\"kind\":\"LIKE\"}");
  }

  HttpResponse<String> comment(Member me, String post) {
    return send(
        "POST",
        POSTS + "/" + post + "/comments",
        me.token(),
        "{\"clientCommentId\":\"" + UUID.randomUUID() + "\",\"text\":\"bình luận\"}");
  }

  long sends(Member me) {
    return jdbc.queryForObject(
        "select count(*) from post_sends where author_id = ?", Long.class, me.id());
  }

  int column(String post, String name) {
    return jdbc.queryForObject(
        "select " + name + " from posts where id = ?::uuid", Integer.class, post);
  }

  Instant time(String table, String column, String post) {
    return jdbc.queryForObject(
            "select created_at from " + table + " where " + column + " = ?::uuid limit 1",
            java.sql.Timestamp.class,
            post)
        .toInstant();
  }

  void cleanUpPosts() {
    ReflectionTestUtils.invokeMethod(context.getBean("postCleanupJob"), "run");
  }
}
