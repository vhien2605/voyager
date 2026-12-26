package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** TC-006 và các giới hạn của API tìm. */
class SearchApiIntegrationTest extends SearchTestSupport {

  private String code(HttpResponse<String> response) {
    return json.readTree(response.body()).path("code").asString("");
  }

  private void assertInvalid(Object request) {
    var response = send(TestKeys.token(SEARCH_SCOPE), json.writeValueAsString(request));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void onlyAServiceWithTheScopeMaySearch() {
    var body = json.writeValueAsString(request("abc", 10, UUID.randomUUID()));

    var anonymous = send(null, body);
    assertThat(anonymous.statusCode()).isEqualTo(401);
    assertThat(code(anonymous)).isEqualTo("UNAUTHENTICATED");
    assertThat(send("khong-phai-token", body).statusCode()).isEqualTo(401);
    for (String token :
        List.of(
            TestKeys.token("openid profile", "USER"),
            TestKeys.token("openid", "USER", "MODERATOR", "ADMIN", "SUPER_ADMIN"),
            TestKeys.token("messages.internal.read"))) {
      var refused = send(token, body);
      assertThat(refused.statusCode()).isEqualTo(403);
      assertThat(code(refused)).isEqualTo("FORBIDDEN");
    }
    assertThat(send(TestKeys.token(SEARCH_SCOPE), body).statusCode()).isEqualTo(200);
  }

  @Test
  void anyOtherPathIsClosed() throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/other"))
            .header("Authorization", "Bearer " + TestKeys.token(SEARCH_SCOPE))
            .build();

    assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
        .isEqualTo(403);
  }

  @Test
  void aBadRequestIsRefused() {
    var chat = UUID.randomUUID();
    assertInvalid(request("a", 10, chat));
    assertInvalid(request("x".repeat(101), 10, chat));
    assertInvalid(request("abc", 0, chat));
    assertInvalid(request("abc", 51, chat));
    assertInvalid(Map.of("conversationIds", List.of(), "size", 10));
    assertInvalid(Map.of("query", "abc", "size", 10));
    assertInvalid(Map.of("query", "abc", "conversationIds", List.of()));
    assertInvalid(Map.of("query", "abc", "conversationIds", List.of("sai"), "size", 10));
    assertInvalid(
        Map.of("query", "abc", "conversationIds", java.util.Arrays.asList((Object) null), "size", 1));
    assertInvalid(
        Map.of("query", "abc", "conversationIds", List.of(), "size", 10, "after", Map.of()));
    var tooMany =
        IntStream.range(0, 10_001).mapToObj(i -> UUID.randomUUID().toString()).toList();
    assertInvalid(Map.of("query", "abc", "conversationIds", tooMany, "size", 10));
    // Thân hơn 1 MB.
    assertInvalid(
        Map.of("query", "abc", "conversationIds", List.of("x".repeat(1_100_000)), "size", 10));
  }

  @Test
  void theAnswerCarriesTheIdsAndTheTimeInMilliseconds() {
    var chat = UUID.randomUUID();
    MESSAGING.send(chat, 7, "đúng dạng", java.time.Instant.parse("2026-12-26T09:08:07.006Z"));
    sync.reconcile();
    assertThat(find("dang", chat)).hasSize(1);

    var item = json.readTree(search(request("dang", 1, chat)).body()).path("items").get(0);

    assertThat(item.path("conversationId").asString()).isEqualTo(chat.toString());
    assertThat(item.path("seq").asLong()).isEqualTo(7);
    assertThat(item.path("sentAt").asString()).isEqualTo("2026-12-26T09:08:07.006Z");
  }

  @Test
  void anElasticsearchThatHangsGives503WithinTwoSecondsAndRecovers() {
    var chat = UUID.randomUUID();
    var docker = ELASTICSEARCH.getDockerClient();
    docker.pauseContainerCmd(ELASTICSEARCH.getContainerId()).exec();
    try {
      long started = System.nanoTime();
      var response = search(request("abc", 10, chat));
      assertThat(response.statusCode()).isEqualTo(503);
      assertThat(code(response)).isEqualTo("SEARCH_UNAVAILABLE");
      assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    } finally {
      docker.unpauseContainerCmd(ELASTICSEARCH.getContainerId()).exec();
    }
    await("tìm lại được", () -> search(request("abc", 10, chat)).statusCode() == 200);
  }
}
