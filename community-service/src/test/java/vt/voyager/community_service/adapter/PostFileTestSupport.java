package vt.voyager.community_service.adapter;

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

/** Xin link, đăng và sửa bài có file, nghe tín hiệu; dùng chung với các bước của chat. */
abstract class PostFileTestSupport extends VideoTestSupport {
  static final String POSTS = "/api/posts";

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
}
