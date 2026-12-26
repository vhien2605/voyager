package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vt.voyager.recommend_service.adapter.inbound.facade.PersonSyncFacade;

/** TC-026: chỉ mục người cho đúng kết quả của câu SQL ở user-service, và tự khớp. */
class PeopleIndexIntegrationTest extends SearchTestSupport {
  private static final String PEOPLE = "recommend.people.q";

  record Named(UUID id, String name, String key, String username) {}

  record Case(String text, String key, List<UUID> ids) {}

  record Dataset(List<Named> people, List<Case> cases) {}

  @Autowired PersonSyncFacade people;

  @BeforeEach
  void emptyPeople() throws IOException {
    USERS.reset();
    var admin = new RabbitAdmin(rabbit);
    await("hàng người đã khai", () -> admin.getQueueInfo(PEOPLE) != null);
    await("hàng người trống", () -> depth(PEOPLE) == 0 && depth(PEOPLE + ".retry") == 0);
    sleep(300);
    admin.purgeQueue(PEOPLE + ".dlq");
    elasticsearch.indices().delete(d -> d.index("people-v1").ignoreUnavailable(true));
    forgetMarks();
    people.reconcile();
    USERS.pages.set(0);
    USERS.lookups.set(0);
  }

  private void forgetMarks() throws IOException {
    for (String mark : List.of("user-service", "user-service.seen")) {
      if (elasticsearch.exists(e -> e.index("sync-marks").id(mark)).value()) {
        elasticsearch.delete(d -> d.index("sync-marks").id(mark));
      }
    }
  }

  private void reread() {
    try {
      elasticsearch.delete(d -> d.index("sync-marks").id("user-service"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    people.reconcile();
  }

  private void changed(UUID id) {
    String body =
        json.writeValueAsString(
            Map.of(
                "eventId", UUID.randomUUID().toString(),
                "type", "user.search.changed",
                "version", 1,
                "occurredAt", Instant.now().toString(),
                "payload", Map.of("userId", id.toString())));
    emit("user.search.changed", body);
  }

  private void emit(String key, String body) {
    rabbit.send(
        "voyager.user",
        key,
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }

  private static Map<String, Object> request(String text, int from, int size, UUID... excluded) {
    var request = new LinkedHashMap<String, Object>();
    request.put("text", text);
    request.put("excludedUserIds", List.of(excluded));
    request.put("from", from);
    request.put("size", size);
    return request;
  }

  private int status(String token, Map<String, Object> request) {
    return post(token, request).statusCode();
  }

  private java.net.http.HttpResponse<String> post(String token, Object body) {
    var request =
        java.net.http.HttpRequest.newBuilder(
                java.net.URI.create("http://localhost:" + port + "/internal/search/people"))
            .header("Content-Type", "application/json")
            .POST(
                java.net.http.HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return http.send(request.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private List<UUID> asked(Map<String, Object> request) {
    var response = post(TestKeys.token(SEARCH_SCOPE), request);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    var ids = new ArrayList<UUID>();
    for (JsonNode id : json.readTree(response.body()).required("userIds")) {
      ids.add(UUID.fromString(id.asString()));
    }
    return ids;
  }

  private List<UUID> found(String text, UUID... excluded) {
    refresh();
    return asked(request(text, 0, 100, excluded));
  }

  private void refresh() {
    try {
      elasticsearch.indices().refresh(r -> r.index("people"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Dataset dataset() {
    try (var file = getClass().getResourceAsStream("/people-search.json")) {
      var data = json.readValue(file.readAllBytes(), Dataset.class);
      data.people().forEach(it -> USERS.put(it.id(), it.key(), it.username(), false));
      return data;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void theIndexGivesTheSameOrderAsTheSqlPageByPage() {
    var data = dataset();
    reread();
    refresh();

    for (int size : new int[] {3, 20}) {
      for (var it : data.cases()) {
        var found = new ArrayList<UUID>();
        int before;
        do {
          before = found.size();
          found.addAll(asked(request(it.key(), before, size)));
        } while (found.size() - before == size);

        assertThat(found).as("'%s' trang %d", it.text(), size).containsExactlyElementsOf(it.ids());
      }
    }
  }

  @Test
  void lockedAndExcludedPeopleNeverComeBack() {
    var an = UUID.randomUUID();
    var khoa = UUID.randomUUID();
    var loai = UUID.randomUUID();
    USERS.put(an, "an", "an.mot", false);
    USERS.put(khoa, "an khoa", "an.khoa", true);
    USERS.put(loai, "an loai", "an.loai", false);
    reread();

    assertThat(found("an", loai)).containsExactly(an);
  }

  @Test
  void anEventCopiesTheCurrentStateAndRemovesAMissingUser() {
    var id = UUID.randomUUID();
    USERS.put(id, "ten cu", "cu.ten", false);
    changed(id);
    await("đã chép", () -> found("ten cu").equals(List.of(id)));

    Instant began = Instant.now();
    USERS.put(id, "ten moi", "moi.ten", false);
    changed(id);
    await("đổi tên", () -> found("ten moi").equals(List.of(id)));
    assertThat(Duration.between(began, Instant.now())).isLessThan(Duration.ofSeconds(5));
    assertThat(found("ten cu")).isEmpty();
    assertThat(found("cu.")).isEmpty();
    assertThat(found("moi.")).containsExactly(id);

    USERS.put(id, "ten moi", "moi.ten", true);
    changed(id);
    await("khoá", () -> found("ten moi").isEmpty());
    USERS.put(id, "ten moi", "moi.ten", false);
    changed(id);
    await("mở khoá", () -> found("ten moi").equals(List.of(id)));

    USERS.people.remove(id);
    changed(id);
    await("không còn", () -> found("ten moi").isEmpty());
  }

  @Test
  void manyEventsAreAskedInFewLookupsOfAtMostAHundred() {
    for (int i = 0; i < 250; i++) {
      var id = UUID.randomUUID();
      USERS.put(id, "nguoi " + i, "nguoi." + i, false);
      changed(id);
    }

    await("đã chép hết", () -> found("nguoi").size() == 100 && depth(PEOPLE) == 0);
    await("đủ 250", () -> asked(request("nguoi", 200, 100)).size() == 50);
    assertThat(USERS.largestLookup.get()).isLessThanOrEqualTo(100);
    assertThat(USERS.lookups.get()).isLessThan(100);
  }

  @Test
  void aFailedLookupIsTriedAgainAndAMalformedEventGoesToTheDeadLetterQueue() {
    var id = UUID.randomUUID();
    USERS.put(id, "thu lai", "thu.lai", false);
    USERS.down = true;
    changed(id);
    await("đã hỏi và hỏng", () -> USERS.lookups.get() > 0);
    USERS.down = false;
    await("thử lại xong", () -> found("thu lai").equals(List.of(id)));

    emit("user.search.changed", "{\"type\":\"user.search.changed\",\"payload\":{}}");
    emit("user.search.changed", "{\"type\":\"social.other\",\"payload\":{\"userId\":\"" + id + "\"}}");
    await("vào DLQ", () -> depth(PEOPLE + ".dlq") == 2);
  }

  /** 20 lượt đổi tên cùng lúc với đọc lại toàn bộ: chỉ mục phải giữ tên mới nhất. */
  @Test
  void renamesDuringAFullRereadEndWithTheNewestNames() throws Exception {
    var ids = new ArrayList<UUID>();
    for (int i = 0; i < 600; i++) {
      var id = UUID.randomUUID();
      ids.add(id);
      USERS.put(id, "cu " + i, "u" + i + ".x", false);
    }
    reread();
    var renamed = ids.stream().limit(20).toList();
    USERS.pageDelayMillis = 500;
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var reading = pool.submit(this::reread);
      await("đang đọc trang đầu", () -> USERS.pages.get() > 2);
      for (var id : renamed) {
        pool.submit(
            () -> {
              USERS.put(id, "moi " + id, "m" + id.toString().substring(0, 8), false);
              changed(id);
            });
      }
      reading.get();
    }

    await(
        "tên mới nhất",
        () -> renamed.stream().allMatch(id -> found("moi " + id).equals(List.of(id))));
    await("hàng trống", () -> depth(PEOPLE) == 0);
    refresh();
    assertThat(asked(request("cu ", 0, 100))).doesNotContainAnyElementsOf(renamed);
    assertThat(copies()).isEqualTo(600);
  }

  private long copies() {
    try {
      refresh();
      return elasticsearch.count(c -> c.index("people")).count();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void aFullReadRemovesCopiesWithoutASourceAndIsDueLikeThePostsOne() throws IOException {
    for (int i = 0; i < 501; i++) {
      USERS.put(UUID.randomUUID(), "nguoi " + i, "n" + i + ".x", false);
    }
    reread();
    assertThat(copies()).isEqualTo(501);
    assertThat(USERS.pages.get()).isEqualTo(2);

    USERS.people.remove(USERS.people.keySet().iterator().next());
    assertThat(people.reconcile()).as("chưa tới hạn").isZero();
    mark("user-service.seen", Duration.ofMinutes(16));
    assertThat(people.reconcile()).as("vừa ngừng quá 15 phút").isEqualTo(500);
    assertThat(copies()).isEqualTo(500);
    mark("user-service", Duration.ofHours(7));
    assertThat(people.reconcile()).as("quá 6 giờ").isEqualTo(500);
    elasticsearch.indices().delete(d -> d.index("people-v1"));
    assertThat(people.reconcile()).as("mất chỉ mục").isEqualTo(500);
  }

  private void mark(String id, Duration ago) throws IOException {
    elasticsearch.index(
        i ->
            i.index("sync-marks")
                .id(id)
                .document(Map.of("mark", Instant.now().minus(ago).toEpochMilli())));
  }

  @Test
  void thereIsNoAnswerUntilTheIndexHasBeenFilledOnce() throws IOException {
    elasticsearch.indices().delete(d -> d.index("people-v1"));
    forgetMarks();
    USERS.down = true;
    try {
      people.reconcile();
    } catch (RuntimeException e) {
      // Nguồn đang ngừng.
    }

    var response = post(TestKeys.token(SEARCH_SCOPE), request("an", 0, 1));

    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(response.body()).contains("SEARCH_UNAVAILABLE");
  }

  @Test
  void onlyServicesWithTheSearchScopeAskAndBadInputIsRefused() {
    assertThat(status(null, request("an", 0, 1))).isEqualTo(401);
    assertThat(status(TestKeys.token("messages.internal.read", "USER"), request("an", 0, 1)))
        .isEqualTo(403);
    String token = TestKeys.token(SEARCH_SCOPE);
    assertThat(status(token, request("🌸", 0, 1))).isEqualTo(400);
    assertThat(status(token, request("a", 0, 1))).isEqualTo(400);
    assertThat(status(token, request("a".repeat(101), 0, 1))).isEqualTo(400);
    assertThat(status(token, request("a\0", 0, 1))).isEqualTo(400);
    assertThat(status(token, request("an", -1, 1))).isEqualTo(400);
    assertThat(status(token, request("an", 0, 0))).isEqualTo(400);
    assertThat(status(token, request("an", 0, 101))).isEqualTo(400);
    assertThat(status(token, request("an", 9_990, 11))).isEqualTo(400);
    assertThat(status(token, request("an", 9_990, 10))).isEqualTo(200);
    assertThat(status(token, request(null, 0, 1))).isEqualTo(400);
  }
}
