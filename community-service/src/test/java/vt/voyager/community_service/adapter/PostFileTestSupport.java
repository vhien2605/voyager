package vt.voyager.community_service.adapter;

import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.amqp.core.MessageBuilder;
import java.time.temporal.ChronoUnit;
import java.time.ZoneOffset;
import java.time.Instant;
import java.net.http.HttpRequest;
import java.net.URI;
import java.io.IOException;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import tools.jackson.databind.JsonNode;

/** Xin link, đăng và sửa bài có file, tải lên RustFS thật, đóng vai media-worker và nghe event. */
abstract class PostFileTestSupport extends ApiTestSupport {
  static final String POSTS = "/api/posts";
  static final byte[] PICTURE = new byte[64];
  static final long HUNDRED_MIB = 100L * 1024 * 1024;

  private String mediaQueue;
  private final List<JsonNode> mediaSeen = new ArrayList<>();

  @Autowired ApplicationContext context;

  @BeforeEach
  void tapMedia() {
    mediaQueue = "test.media." + UUID.randomUUID();
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(mediaQueue, false, false, false, null);
          channel.queueBind(mediaQueue, "voyager.community", "media.#");
          return null;
        });
  }

  @AfterEach
  void untapMedia() {
    rabbit.execute(channel -> channel.queueDelete(mediaQueue));
    mediaSeen.clear();
  }

  private String signalQueue;
  private final List<JsonNode> signalsSeen = new ArrayList<>();

  @BeforeEach
  void tapSignals() {
    signalQueue = "test.signal." + UUID.randomUUID();
    rabbit.execute(
        channel -> {
          channel.queueDeclare(signalQueue, false, false, false, null);
          channel.queueBind(signalQueue, "voyager.community", "signal.#");
          return null;
        });
  }

  @AfterEach
  void untapSignals() {
    rabbit.execute(channel -> channel.queueDelete(signalQueue));
    signalsSeen.clear();
  }

  /** Mọi tín hiệu đã tới của một bài. */
  List<JsonNode> signals(String postId) {
    for (var message = rabbit.receive(signalQueue);
        message != null;
        message = rabbit.receive(signalQueue)) {
      signalsSeen.add(json.readTree(message.getBody()));
    }
    return signalsSeen.stream()
        .filter(it -> it.path("payload").path("postId").asString("").equals(postId))
        .toList();
  }

  Member author() {
    var member = member();
    USERS.name(member.id(), "An");
    return member;
  }

  static String file(String kind, String contentType, long size) {
    return "{\"kind\":\"%s\",\"contentType\":\"%s\",\"size\":%d}"
        .formatted(kind, contentType, size);
  }

  static String video(long size) {
    return file("VIDEO", "video/mp4", size);
  }

  /** PUT như trình duyệt: đúng hai header đã ký. */
  int put(String url, String contentType, byte[] bytes) {
    var request =
        HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", contentType)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
            .build();
    try {
      return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  static String picture() {
    return file("IMAGE", "image/jpeg", PICTURE.length);
  }

  static String movie() {
    return video(PICTURE.length);
  }

  HttpResponse<String> requestPostFiles(Member me, String... files) {
    return send(
        "POST",
        POSTS + "/attachments",
        me.token(),
        "{\"files\":[" + String.join(",", files) + "]}");
  }

  /** Xin link rồi tải đủ; {@code upload} false là chỉ xin. */
  List<String> postFiles(Member me, boolean upload, String... files) {
    var response = requestPostFiles(me, files);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var ids = new ArrayList<String>();
    int i = 0;
    for (var item : body(response).path("items")) {
      if (upload) {
        var type = files[i].contains("VIDEO") ? "video/mp4" : "image/jpeg";
        assertThat(put(item.path("uploadUrl").asString(), type, PICTURE)).isEqualTo(200);
      }
      ids.add(item.path("attachmentId").asString());
      i++;
    }
    return ids;
  }

  List<String> pictures(Member me, int count) {
    var files = new String[count];
    for (int i = 0; i < count; i++) {
      files[i] = picture();
    }
    return postFiles(me, true, files);
  }

  String onePicture(Member me) {
    return pictures(me, 1).getFirst();
  }

  String oneVideo(Member me) {
    return postFiles(me, true, movie()).getFirst();
  }

  HttpResponse<String> publishFiles(
      Member me, UUID clientId, String text, String visibility, List<String> ids) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientPostId", clientId);
    body.put("text", text);
    body.put("visibility", visibility);
    body.put("attachmentIds", ids);
    return send("POST", POSTS, me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> publishFiles(Member me, String text, List<String> ids) {
    return publishFiles(me, UUID.randomUUID(), text, "PUBLIC", ids);
  }

  /** Đăng và trả mã bài. */
  String published(Member me, String text, List<String> ids) {
    var response = publishFiles(me, text, ids);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return body(response).path("id").asString();
  }

  HttpResponse<String> editFiles(
      Member me, String post, long version, String text, List<String> ids) {
    var body = new LinkedHashMap<String, Object>();
    body.put("version", version);
    body.put("text", text);
    body.put("visibility", "PUBLIC");
    body.put("attachmentIds", ids);
    return send("PUT", POSTS + "/" + post, me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> viewPost(Member me, String post) {
    return call("GET", POSTS + "/" + post, me.token());
  }

  HttpResponse<String> deletePost(Member me, String post) {
    return call("DELETE", POSTS + "/" + post, me.token());
  }

  static List<String> attachmentIds(JsonNode post) {
    var ids = new ArrayList<String>();
    post.path("attachments").forEach(it -> ids.add(it.path("id").asString()));
    return ids;
  }

  Map<String, Object> fileRow(String id) {
    var rows = jdbc.queryForList("select * from post_attachments where id = ?::uuid", id);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  Map<String, Object> postRow(String id) {
    var rows = jdbc.queryForList("select * from posts where id = ?::uuid", id);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  long postsOf(Member author) {
    return jdbc.queryForObject(
        "select count(*) from posts where author_id = ?", Long.class, author.id());
  }

  long filesOf(String post) {
    return jdbc.queryForObject(
        "select count(*) from post_attachments where post_id = ?::uuid", Long.class, post);
  }

  /** Xử lý xong một file và chờ consumer làm xong. */
  UUID processed(String file) {
    var asset = UUID.randomUUID();
    var event = UUID.randomUUID();
    ready(event, file, asset);
    awaitHandled(event);
    return asset;
  }

  void broke(String file) {
    var event = UUID.randomUUID();
    failed(event, file, "INVALID_FILE");
    awaitHandled(event);
  }

  /** Đẩy lùi giờ xin và giờ bắt đầu xử lý của một file. */
  void aged(String file, Duration ago) {
    var at = CLOCK.instant().minus(ago).atOffset(java.time.ZoneOffset.UTC);
    jdbc.update(
        "update post_attachments set created_at = ?, processing_started_at ="
            + " case when processing_started_at is null then null else ?::timestamptz end"
            + " where id = ?::uuid",
        at,
        at.toString(),
        file);
  }

  private void result(UUID eventId, String type, String payload) {
    String envelope =
        ("{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-25T00:00:00Z\",\"payload\":%s}")
            .formatted(eventId, type, payload);
    rabbit.send("voyager.media", type, MessageBuilder.withBody(envelope.getBytes()).build());
  }

  void ready(UUID eventId, String attachment, UUID asset) {
    result(
        eventId,
        "media.attachment.ready",
        ("{\"attachmentId\":\"%s\",\"assetId\":\"%s\",\"width\":2048,\"height\":1536,"
                + "\"durationMs\":null}")
            .formatted(attachment, asset));
  }

  void failed(UUID eventId, String attachment, String code) {
    result(
        eventId,
        "media.attachment.failed",
        "{\"attachmentId\":\"%s\",\"code\":\"%s\"}".formatted(attachment, code));
  }

  /** Chờ consumer xử lý xong: event đã vào inbox. */
  void awaitHandled(UUID... eventIds) {
    for (var id : eventIds) {
      await(
          () ->
              jdbc.queryForObject(
                      "select count(*) from inbox_messages where event_id = ?", Long.class, id)
                  == 1);
    }
  }

  void awaitOutbox() {
    await(() -> jdbc.queryForObject("select count(*) from outbox_events", Long.class) == 0);
    pause(200);
  }

  /** Mọi event media.* đã phát từ đầu test. */
  List<JsonNode> media(String type) {
    for (var message = rabbit.receive(mediaQueue);
        message != null;
        message = rabbit.receive(mediaQueue)) {
      mediaSeen.add(json.readTree(message.getBody()));
    }
    return mediaSeen.stream().filter(it -> it.path("type").asString().equals(type)).toList();
  }

  /** Số lần assetId này được yêu cầu xoá. */
  long deletions(UUID asset) {
    return media("media.delete.requested").stream()
        .filter(it -> it.path("payload").path("assetId").asString().equals(asset.toString()))
        .count();
  }

  /** Lượt đã xin cách đây {@code askedAgo}; {@code sentAgo} null là chưa gửi. */
  void uses(Member owner, int count, Duration askedAgo, Duration sentAgo) {
    var now = CLOCK.instant().truncatedTo(ChronoUnit.MICROS);
    for (int i = 0; i < count; i++) {
      jdbc.update(
          "insert into video_sends (attachment_id, owner_id, requested_at, sent_at)"
              + " values (gen_random_uuid(), ?, ?, ?)",
          owner.id(),
          now.minus(askedAgo).atOffset(ZoneOffset.UTC),
          sentAgo == null ? null : now.minus(sentAgo).atOffset(ZoneOffset.UTC));
    }
  }

  void sentUses(Member owner, int count) {
    uses(owner, count, Duration.ofHours(2), Duration.ofHours(2));
  }

  long useCount(Member owner) {
    return jdbc.queryForObject(
        "select count(*) from video_sends where owner_id = ?", Long.class, owner.id());
  }

  Map<String, Object> use(String attachment) {
    var rows =
        jdbc.queryForList(
            "select requested_at, sent_at from video_sends where attachment_id = ?::uuid",
            attachment);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  Instant useTime(String attachment, String column) {
    var time = (java.sql.Timestamp) use(attachment).get(column);
    return time == null ? null : time.toInstant();
  }

  Instant retryAt(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(429);
    assertThat(code(response)).isEqualTo("VIDEO_LIMIT");
    return Instant.parse(body(response).path("retryAt").asString());
  }

  void cleanUp() {
    ReflectionTestUtils.invokeMethod(context.getBean("attachmentCleanupJob"), "run");
  }

  long deadlocks() {
    return jdbc.queryForObject(
        "select deadlocks from pg_stat_database where datname = current_database()", Long.class);
  }

  static List<Integer> codes(List<HttpResponse<String>> answers) {
    return answers.stream().map(HttpResponse::statusCode).toList();
  }
}
