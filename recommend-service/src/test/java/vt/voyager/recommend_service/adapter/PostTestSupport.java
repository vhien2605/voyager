package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vt.voyager.recommend_service.adapter.inbound.facade.HashtagFacade;
import vt.voyager.recommend_service.adapter.inbound.facade.PostSyncFacade;

/** community-service giả; mỗi test bắt đầu với chỉ mục bài đã dựng xong và trống. */
abstract class PostTestSupport extends SearchTestSupport {
  static final String PUBLISHING = "recommend.publishing.q";
  static final String POSTS = "recommend.posts.q";
  static final String REPLIES = "community.publishing.q";

  @Autowired PostSyncFacade postSync;
  @Autowired HashtagFacade hashtagSync;

  @BeforeEach
  void emptyPosts() throws IOException {
    COMMUNITY.reset();
    var admin = new RabbitAdmin(rabbit);
    await("hàng lệnh đã khai", () -> admin.getQueueInfo(PUBLISHING) != null);
    await(
        "hàng lệnh và hàng mã bài trống",
        () ->
            depth(PUBLISHING) == 0
                && depth(PUBLISHING + ".retry") == 0
                && depth(POSTS) == 0
                && depth(POSTS + ".retry") == 0);
    sleep(300);
    admin.purgeQueue(PUBLISHING + ".dlq");
    admin.purgeQueue(POSTS + ".dlq");
    admin.purgeQueue(REPLIES);
    elasticsearch.indices().delete(d -> d.index("posts-v1", "hashtags-v1").ignoreUnavailable(true));
    for (String mark : List.of("community-service", "community-service.seen")) {
      if (elasticsearch.exists(e -> e.index("sync-marks").id(mark)).value()) {
        elasticsearch.delete(d -> d.index("sync-marks").id(mark));
      }
    }
    postSync.reconcile();
    COMMUNITY.pages.set(0);
    COMMUNITY.lookups.set(0);
  }

  /** Đọc toàn bộ ngay, như khi mất mốc. */
  void reread() {
    try {
      elasticsearch.delete(d -> d.index("sync-marks").id("community-service"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    postSync.reconcile();
  }

  private void send(String type, Map<String, Object> payload) {
    var envelope = new LinkedHashMap<String, Object>();
    envelope.put("eventId", UUID.randomUUID().toString());
    envelope.put("type", type);
    envelope.put("version", 1);
    envelope.put("occurredAt", Instant.now().toString());
    envelope.put("source", "community-service");
    envelope.put("payload", payload);
    rabbit.send(
        "voyager.community",
        type,
        MessageBuilder.withBody(
                json.writeValueAsString(envelope).getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }

  void command(UUID postId, long version, Instant deadline) {
    send(
        "post.index.requested",
        Map.of("postId", postId.toString(), "version", version, "deadline", deadline.toString()));
  }

  void command(FakeCommunityService.Post post) {
    command(post.id, post.version, Instant.now().plusSeconds(20));
  }

  void postChanged(UUID postId, long version) {
    send("post.index.changed", Map.of("postId", postId.toString(), "version", version));
  }

  void postEvent(String type, UUID postId) {
    send(type, Map.of("postId", postId.toString(), "actorId", UUID.randomUUID().toString()));
  }

  /** Câu trả lời kế tiếp cho community-service, hoặc null khi hết giờ. */
  JsonNode reply(long timeoutMillis) {
    var message = rabbit.receive(REPLIES, timeoutMillis);
    return message == null ? null : json.readTree(message.getBody());
  }

  HttpResponse<String> call(String path, String token, Object body) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/" + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  JsonNode ok(String path, Object body) {
    var response = call(path, TestKeys.token(SEARCH_SCOPE), body);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body());
  }

  static Map<String, Object> searchRequest(UUID viewer, String... words) {
    var request = new LinkedHashMap<String, Object>();
    request.put("words", List.of(words));
    request.put("viewerId", viewer.toString());
    request.put("friendIds", List.of());
    request.put("excludedAuthorIds", List.of());
    request.put("after", null);
    request.put("size", 100);
    return request;
  }

  /** Mã bài theo thứ tự tìm ra, không làm mới chỉ mục. */
  List<UUID> searched(Map<String, Object> request) {
    var ids = new ArrayList<UUID>();
    for (JsonNode item : ok("search/posts", request).path("items")) {
      ids.add(UUID.fromString(item.path("id").asString()));
    }
    return ids;
  }

  List<UUID> found(String... words) {
    refresh("posts");
    return searched(searchRequest(UUID.randomUUID(), words));
  }

  void refresh(String index) {
    try {
      elasticsearch.indices().refresh(r -> r.index(index));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Số người trong bản sao; -1 khi không có bản sao. */
  int peopleOf(UUID postId) {
    try {
      refresh("posts");
      var hits =
          elasticsearch
              .search(
                  s ->
                      s.index("posts")
                          .query(q -> q.ids(i -> i.values(postId.toString())))
                          .docvalueFields(f -> f.field("people")),
                  Map.class)
              .hits()
              .hits();
      return hits.isEmpty()
          ? -1
          : hits.getFirst().fields().get("people").toJson().asJsonArray().getInt(0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  long copies() {
    try {
      refresh("posts");
      return elasticsearch.count(c -> c.index("posts")).count();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
