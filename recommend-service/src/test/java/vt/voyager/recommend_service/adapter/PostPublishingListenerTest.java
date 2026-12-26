package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import tools.jackson.databind.JsonNode;

/** TC-009: lệnh của Saga. */
class PostPublishingListenerTest extends PostTestSupport {

  private static String id(JsonNode reply) {
    return reply.path("payload").path("postId").asString();
  }

  private FakeCommunityService.Post waiting(String text) {
    var post = new FakeCommunityService.Post().text(text);
    post.published = false;
    return COMMUNITY.add(post);
  }

  private void readOnly(boolean on) throws IOException {
    elasticsearch
        .indices()
        .putSettings(
            p ->
                p.index("posts-v1")
                    .settings(s -> s.blocks(b -> b.readOnlyAllowDelete(on))));
  }

  @Test
  void completedComesOnlyOnceTheCopyCanBeFound() {
    var post = waiting("Tắm biển Đà Nẵng");

    command(post);
    var reply = reply(10_000);

    assertThat(reply.path("type").asString()).isEqualTo("post.index.completed");
    assertThat(reply.path("source").asString()).isEqualTo("recommend-service");
    assertThat(reply.path("version").asInt()).isEqualTo(1);
    assertThat(id(reply)).isEqualTo(post.id.toString());
    assertThat(reply.path("payload").path("version").asLong()).isEqualTo(1);
    var request = searchRequest(post.authorId, "da", "nang", "bien");
    assertThat(searched(request)).containsExactly(post.id);
  }

  /** Keycloak cấp quyền sau khi service đã lấy token: xin token mới, không chờ token cũ hết hạn. */
  @Test
  void aTokenWithoutTheScopeIsReplacedSoThePostStillGoesLive() {
    command(waiting("trước"));
    assertThat(reply(10_000)).isNotNull();
    int issued = MESSAGING.tokens.get();
    COMMUNITY.forbidden.set(1);
    var post = waiting("quyền vừa cấp");

    command(post);

    assertThat(id(reply(10_000))).isEqualTo(post.id.toString());
    assertThat(MESSAGING.tokens.get()).isEqualTo(issued + 1);
  }

  @Test
  void aWaitingEditIsFoundByTheWordsOfBothTexts() {
    var post = new FakeCommunityService.Post().text("chữ cũ");
    post.draftText = "chữ mới tinh";
    COMMUNITY.add(post);

    command(post);

    assertThat(reply(10_000)).isNotNull();
    assertThat(searched(searchRequest(post.authorId, "cu"))).containsExactly(post.id);
    assertThat(searched(searchRequest(post.authorId, "tinh"))).containsExactly(post.id);
  }

  @Test
  void repeatedAndOutOfOrderCommandsAnswerWithTheirOwnVersionAndKeepTheNewestText() {
    var post = waiting("bản mới");
    post.version = 3;

    command(post.id, 3, Instant.now().plusSeconds(20));
    command(post.id, 3, Instant.now().plusSeconds(20));
    command(post.id, 2, Instant.now().plusSeconds(20));

    var versions = new HashSet<Long>();
    for (int i = 0; i < 3; i++) {
      versions.add(reply(10_000).path("payload").path("version").asLong());
    }
    assertThat(versions).containsExactlyInAnyOrder(2L, 3L);
    assertThat(found("moi")).containsExactly(post.id);
  }

  @Test
  void anExpiredCommandIsDroppedAndAGonePostLosesItsCopy() {
    var expired = waiting("quá hạn");
    var gone = waiting("sẽ mất");
    command(gone);
    assertThat(reply(10_000)).isNotNull();
    COMMUNITY.posts.remove(gone.id);

    command(expired.id, 1, Instant.now().minusSeconds(1));
    command(gone);

    await("bản sao mất", () -> copies() == 0);
    assertThat(reply(1_000)).isNull();
  }

  @Test
  void aMissingIndexIsCreatedAtOnceAndSearchWaitsForTheFullRead() throws IOException {
    var post = waiting("chỉ mục đã mất");
    elasticsearch.indices().delete(d -> d.index("posts-v1"));

    command(post);

    assertThat(reply(10_000).path("type").asString()).isEqualTo("post.index.completed");
    var response =
        call("search/posts", TestKeys.token(SEARCH_SCOPE), searchRequest(post.authorId, "mat"));
    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(response.body()).contains("SEARCH_UNAVAILABLE");
    postSync.reconcile();
    assertThat(found("mat")).containsExactly(post.id);
  }

  @Test
  void aReadOnlyIndexRejectsAtOnce() throws IOException {
    var post = waiting("đầy đĩa");
    readOnly(true);
    try {
      command(post);

      var reply = reply(10_000);
      assertThat(reply.path("type").asString()).isEqualTo("post.index.rejected");
      assertThat(reply.path("payload").path("reason").asString()).isEqualTo("INDEX_READ_ONLY");
      assertThat(reply.path("payload").path("version").asLong()).isEqualTo(1);
    } finally {
      readOnly(false);
    }
  }

  @Test
  void aCommandIsTriedAgainUntilTheSourceIsBack() {
    var post = waiting("chờ nguồn");
    COMMUNITY.down = true;
    command(post);
    assertThat(reply(1_500)).isNull();

    COMMUNITY.down = false;

    assertThat(id(reply(10_000))).isEqualTo(post.id.toString());
  }

  @Test
  void aCallThatHangsDoesNotHoldBackTheCommandsBehindIt() {
    var stuck = waiting("bài treo");
    COMMUNITY.hanging.add(stuck.id);
    command(stuck);
    Set<String> expected = new HashSet<>();
    for (int i = 0; i < 5; i++) {
      var post = waiting("bài sau " + i);
      expected.add(post.id.toString());
      command(post);
    }

    Set<String> answered = new HashSet<>();
    long start = System.nanoTime();
    for (int i = 0; i < 5; i++) {
      answered.add(id(reply(15_000)));
    }

    assertThat(answered).isEqualTo(expected);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    COMMUNITY.hanging.clear();
    assertThat(id(reply(15_000))).isEqualTo(stuck.id.toString());
  }

  @Test
  void aCommandIsAnsweredOnceElasticsearchRespondsAgainAndSearchSaysUnavailableMeanwhile() {
    var post = waiting("es treo");
    var docker = ELASTICSEARCH.getDockerClient();
    docker.pauseContainerCmd(ELASTICSEARCH.getContainerId()).exec();
    try {
      command(post);
      var response =
          call("search/posts", TestKeys.token(SEARCH_SCOPE), searchRequest(post.authorId, "es"));
      assertThat(response.statusCode()).isEqualTo(503);
      assertThat(reply(3_000)).isNull();
    } finally {
      docker.unpauseContainerCmd(ELASTICSEARCH.getContainerId()).exec();
    }

    assertThat(reply(20_000).path("type").asString()).isEqualTo("post.index.completed");
  }

  @Test
  void aCommandThatCannotBeReadGoesToTheDeadLetterQueue() {
    rabbit.send(
        "voyager.community",
        "post.index.requested",
        MessageBuilder.withBody(
                json.writeValueAsString(Map.of("payload", Map.of("postId", "x")))
                    .getBytes(StandardCharsets.UTF_8))
            .build());

    await("vào hàng lỗi", () -> depth(PUBLISHING + ".dlq") == 1);
  }
}
