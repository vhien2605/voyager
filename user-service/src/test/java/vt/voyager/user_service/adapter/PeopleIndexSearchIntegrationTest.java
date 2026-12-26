package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/** TC-026: tìm người qua recommend-service, user-service vẫn quyết định ai được thấy. */
class PeopleIndexSearchIntegrationTest extends SocialTestSupport {
  private static final String PATH = "/api/users/search";
  static final FakeRecommendService RECOMMEND = new FakeRecommendService();

  @DynamicPropertySource
  static void dependencies(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", RECOMMEND::url);
    registry.add("voyager.keycloak.internal-client-secret", () -> "test-secret");
    registry.add("voyager.keycloak.poll-interval", () -> "1h");
    registry.add(
        "spring.cloud.discovery.client.simple.instances.recommend-service[0].uri", RECOMMEND::url);
  }

  private Member me;

  @BeforeEach
  void clean() {
    jdbc.execute("truncate users cascade");
    RECOMMEND.reset();
    me = member();
  }

  private Member person(String name) {
    var member = member();
    jdbc.update("update users set display_name = ? where user_id = ?", name, member.id());
    return member;
  }

  private HttpResponse<String> search(String body) {
    return send("POST", PATH, me.token(), body);
  }

  private JsonNode found(String body) {
    return read(search(body));
  }

  private static List<UUID> ids(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(it -> UUID.fromString(it.get("userId").asString()))
        .toList();
  }

  @Test
  void theOrderComesFromTheIndexAndTheProfilesFromTheDatabase() {
    var an = person("Zed");
    var binh = person("An");
    var chi = person("Bình An");
    RECOMMEND.ids = List.of(an.id(), binh.id(), chi.id());

    var first = found("{\"q\":\"  @Án \",\"size\":2}");
    var second = found("{\"q\":\"Án\",\"page\":1,\"size\":2}");

    assertThat(ids(first)).containsExactly(an.id(), binh.id());
    assertThat(first.get("hasNext").asBoolean()).isTrue();
    assertThat(first.get("items").get(0).propertyNames())
        .containsExactlyInAnyOrder("userId", "username", "displayName", "avatar", "relationship");
    assertThat(ids(second)).containsExactly(chi.id());
    assertThat(second.get("hasNext").asBoolean()).isFalse();
    var call = RECOMMEND.calls.getLast();
    assertThat(call.body().get("text").asString()).isEqualTo("an");
    assertThat(call.body().get("from").asInt()).isEqualTo(2);
    assertThat(call.body().get("size").asInt()).isEqualTo(3);
    assertThat(call.body().get("excludedUserIds").toString()).contains(me.id().toString());
    assertThat(call.authorization()).isEqualTo("Bearer t");
    assertThat(RECOMMEND.tokenRequests.getFirst()).contains("client_id=user-service&");
  }

  @Test
  void aWrongIndexNeverShowsALockedOrBlockedPersonNorOneself() {
    var shown = person("An Hiện");
    var locked = person("An Khoá");
    var iBlock = person("An Chặn");
    var blocksMe = person("An Bị Chặn");
    lockAccount(locked, true);
    block(me, iBlock);
    block(blocksMe, me);
    RECOMMEND.ids =
        List.of(locked.id(), iBlock.id(), me.id(), UUID.randomUUID(), blocksMe.id(), shown.id());

    assertThat(ids(found("{\"q\":\"an\"}"))).containsExactly(shown.id());
    assertThat(RECOMMEND.calls.getLast().body().get("excludedUserIds").toString())
        .contains(me.id().toString(), iBlock.id().toString(), blocksMe.id().toString());
  }

  /** Chặn xen giữa lúc đã gửi danh sách loại và lúc đọc hồ sơ. */
  @Test
  void aBlockMadeAfterTheIndexWasAskedIsRespected() throws Exception {
    var other = person("An Mới");
    RECOMMEND.ids = List.of(other.id());
    RECOMMEND.delayMillis = 600;
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var searching = pool.submit(() -> found("{\"q\":\"an\"}"));
      long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (RECOMMEND.calls.isEmpty()) {
        assertThat(System.nanoTime()).as("chưa hỏi chỉ mục").isLessThan(end);
        Thread.sleep(10);
      }
      block(other, me);

      assertThat(ids(searching.get(10, TimeUnit.SECONDS))).isEmpty();
    }
    assertThat(RECOMMEND.calls.getLast().body().get("excludedUserIds").toString())
        .doesNotContain(other.id().toString());
  }

  @ParameterizedTest
  @ValueSource(strings = {"slow", "503", "400", "not json", "{}", "{\"userIds\":[null]}"})
  void theSqlAnswersWhenRecommendServiceCannot(String failure) {
    var an = person("An Toàn");
    RECOMMEND.ids = List.of(UUID.randomUUID());
    switch (failure) {
      case "slow" -> RECOMMEND.delayMillis = 2_500;
      case "503", "400" -> RECOMMEND.status = Integer.parseInt(failure);
      default -> RECOMMEND.body = failure;
    }
    long started = System.nanoTime();

    assertThat(ids(found("{\"q\":\"toan\"}"))).containsExactly(an.id());
    assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(2_400);
    assertThat(RECOMMEND.calls).hasSize(1);
  }

  @Test
  void deeperThanElasticsearchGoesIsAnsweredByTheSqlWithoutAsking() {
    assertThat(ids(found("{\"q\":\"an\",\"page\":500,\"size\":20}"))).isEmpty();
    assertThat(RECOMMEND.calls).isEmpty();
  }

  @Test
  void moreBlocksThanTheIndexTakesIsAnsweredByTheSql() {
    var an = person("An Toàn");
    jdbc.update(
        "insert into users (user_id, email, display_name, language, currency)"
            + " select gen_random_uuid(), 'b' || n || '@example.test', 'x', 'vi', 'VND'"
            + " from generate_series(1, 10000) n");
    jdbc.update(
        "insert into user_blocks (blocker_id, blocked_id, created_at)"
            + " select ?, user_id, now() from users where display_name = 'x'",
        me.id());

    assertThat(ids(found("{\"q\":\"toan\"}"))).containsExactly(an.id());
    assertThat(RECOMMEND.calls).isEmpty();
  }

  /** Câu dự phòng chạy tối đa 4 cùng lúc; hết chỗ sau 500 mili giây thì 503, không bao giờ 500. */
  @Test
  void theFifthFallbackAtTheSameTimeIsRefused() throws Exception {
    person("An Toàn");
    RECOMMEND.status = 503;
    List<HttpResponse<String>> answers = new ArrayList<>();
    try (Connection held =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var statement = held.createStatement();
        var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      held.setAutoCommit(false);
      statement.execute("lock table users in access exclusive mode");
      List<Callable<HttpResponse<String>>> searches =
          IntStream.range(0, 6)
              .<Callable<HttpResponse<String>>>mapToObj(i -> () -> search("{\"q\":\"toan\"}"))
              .toList();
      var running = searches.stream().map(pool::submit).toList();
      // Bốn câu đang chờ khoá; hai câu còn lại hết hạn chờ chỗ.
      Thread.sleep(1_200);
      held.rollback();
      for (var it : running) {
        answers.add(it.get(10, TimeUnit.SECONDS));
      }
    } catch (SQLException e) {
      throw new AssertionError(e);
    }

    assertThat(answers).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(
        200, 200, 200, 200, 503, 503);
    assertThat(answers.stream().filter(it -> it.statusCode() == 503).findFirst().orElseThrow()
            .body())
        .contains("\"code\":\"SEARCH_UNAVAILABLE\"");
  }

  private void block(Member blocker, Member blocked) {
    jdbc.update(
        "insert into user_blocks (blocker_id, blocked_id, created_at) values (?, ?, now())",
        blocker.id(), blocked.id());
  }
}
