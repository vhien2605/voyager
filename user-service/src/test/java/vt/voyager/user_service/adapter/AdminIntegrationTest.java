package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

/** TC-018, TC-019, TC-020, TC-022; Keycloak Admin API được giả lập, Redis và PostgreSQL thật. */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(
    properties = {
      "spring.datasource.hikari.maximum-pool-size=2",
      "spring.datasource.hikari.connection-timeout=2000"
    })
class AdminIntegrationTest extends ApiTestSupport {

  private static final String USERS = "/api/admin/users";
  private static final List<String> LEVELS =
      List.of("USER", "MODERATOR", "ADMIN", "SUPER_ADMIN");

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  /** Cấp của từng tài khoản và các lệnh đã gửi tới Keycloak giả. */
  static final Map<UUID, String> ROLES = new ConcurrentHashMap<>();
  static final List<String> COMMANDS = new ArrayList<>();
  static volatile boolean keycloakDown;
  static final HttpServer KEYCLOAK = keycloak();

  static {
    REDIS.start();
  }

  @DynamicPropertySource
  static void keycloakProperties(DynamicPropertyRegistry registry) {
    registry.add(
        "voyager.keycloak.base-url",
        () -> "http://localhost:" + KEYCLOAK.getAddress().getPort());
    registry.add("voyager.keycloak.client-secret", () -> "test-secret");
    registry.add("voyager.keycloak.poll-interval", () -> "1h");
  }

  @AfterAll
  static void stop() {
    KEYCLOAK.stop(0);
  }

  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    keycloakDown = false;
    COMMANDS.clear();
    jdbc.update("delete from audit_entries");
  }

  private record Person(UUID id, String email, String token) {}

  private Person person(String level) {
    UUID id = UUID.randomUUID();
    String email = level.toLowerCase() + "-" + id + "@example.test";
    ROLES.put(id, level);
    var token = token(id, email, KEY, LEVELS.subList(0, LEVELS.indexOf(level) + 1), 300);
    call("GET", "/api/users/me", token);
    return new Person(id, email, token);
  }

  @Test
  void anAdminSeesOnlyLowerAccountsAndASuperAdminSeesAll() {
    var user = person("USER");
    var moderator = person("MODERATOR");
    var otherAdmin = person("ADMIN");
    var admin = person("ADMIN");
    var root = person("SUPER_ADMIN");

    for (var target : List.of(user, moderator)) {
      assertThat(search(admin, target.email()).body())
          .contains("\"total\":1", target.id().toString());
    }
    assertThat(search(admin, otherAdmin.email()).body()).contains("\"total\":0");
    assertThat(search(admin, root.email()).body()).contains("\"total\":0");
    assertThat(search(root, otherAdmin.email()).body())
        .contains("\"total\":1", "\"roleLevel\":\"ADMIN\"", "\"locked\":false");
    assertThat(search(moderator, user.email()).statusCode()).isEqualTo(403);
    assertThat(search(user, user.email()).statusCode()).isEqualTo(403);
    assertThat(audit("SEARCH")).containsEntry("SUCCESS", 5L).containsEntry("DENIED", 2L);
  }

  /** C-05: nhiều request quản trị cùng lúc, kể cả bị từ chối, không được làm cạn pool. */
  @Test
  void manyConcurrentRequestsDoNotExhaustTheConnectionPool() {
    var user = person("USER");

    var statuses =
        java.util.stream.IntStream.range(0, 40)
            .mapToObj(
                i -> java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> call("GET", USERS, user.token()).statusCode()))
            .toList()
            .stream()
            .map(java.util.concurrent.CompletableFuture::join)
            .toList();

    assertThat(statuses).containsOnly(403);
    assertThat(audit("SEARCH")).containsEntry("DENIED", 40L);
  }

  @Test
  void searchTreatsWildcardsAsTextAndLimitsThePageSize() {
    var admin = person("ADMIN");
    person("USER");

    assertThat(search(admin, "%25").body()).contains("\"total\":0");
    assertThat(call("GET", USERS + "?size=101", admin.token()).statusCode()).isEqualTo(400);
    assertThat(call("GET", USERS + "?page=-1", admin.token()).statusCode()).isEqualTo(400);
    assertThat(call("GET", USERS + "?size=1", admin.token()).body()).contains("\"size\":1");
  }

  /** Ma trận R4 đến R8: mọi cặp người làm và đối tượng, cả khoá lẫn cấp, thu hồi role. */
  static Stream<Arguments> matrix() {
    return LEVELS.stream()
        .flatMap(actor -> LEVELS.stream().map(target -> Arguments.of(actor, target)));
  }

  @ParameterizedTest
  @MethodSource("matrix")
  void enforcesTheHierarchyForEveryPair(String actorLevel, String targetLevel) {
    var actor = person(actorLevel);
    var target = person(targetLevel);
    int rank = LEVELS.indexOf(actorLevel);
    boolean manages = rank >= 2 && LEVELS.indexOf(targetLevel) < rank;

    expect(manages, lock(actor, target, true));
    expect(manages && rank > 1, grant(actor, target, "MODERATOR"));
    expect(manages && rank > 1, revoke(actor, target, "MODERATOR"));
    expect(manages && rank > 2, grant(actor, target, "ADMIN"));
    expect(false, grant(actor, target, "SUPER_ADMIN"));

    long attempts = jdbc.queryForObject("select count(*) from audit_entries", Long.class);
    assertThat(attempts).isEqualTo(5);
    if (!manages) {
      assertThat(COMMANDS).isEmpty();
    }
  }

  private static void expect(boolean allowed, HttpResponse<String> response) {
    if (allowed) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    } else {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(403);
      assertThat(response.body()).contains("ROLE_HIERARCHY_VIOLATION");
    }
  }

  /** TC-026: khoá, mở khoá tới được chỉ mục người, và đi cùng giao dịch với chính thay đổi. */
  @Test
  void lockingAndUnlockingTellTheSearchIndex() {
    var admin = person("ADMIN");
    var target = person("USER");
    String about =
        "select count(*) from outbox_events where type = 'user.search.changed'"
            + " and payload like '%" + target.id() + "%'";
    jdbc.update("delete from outbox_events");

    expect(true, lock(admin, target, true));
    expect(true, lock(admin, target, false));
    assertThat(jdbc.queryForObject(about, Integer.class)).isEqualTo(2);

    jdbc.execute(
        "create function refuse_lock_event() returns trigger language plpgsql as"
            + " $$ begin raise exception 'no'; end $$");
    jdbc.execute(
        "create trigger refuse before insert on outbox_events for each row"
            + " when (new.type = 'user.search.changed') execute function refuse_lock_event()");
    try {
      assertThat(lock(admin, target, true).statusCode()).isEqualTo(503);
    } finally {
      jdbc.execute("drop trigger refuse on outbox_events");
      jdbc.execute("drop function refuse_lock_event");
    }
    assertThat(
            jdbc.queryForObject(
                "select locked from users where user_id = ?", Boolean.class, target.id()))
        .isFalse();
  }

  @Test
  void nobodyActsOnThemselves() {
    var root = person("SUPER_ADMIN");

    expect(false, lock(root, root, true));
    expect(false, revoke(root, root, "ADMIN"));
    assertThat(COMMANDS).isEmpty();
  }

  @Test
  void lockingDisablesEndsSessionsAndRejectsTheOldToken() {
    var admin = person("ADMIN");
    var target = person("USER");

    var locked = lock(admin, target, true);

    assertThat(locked.body()).contains("\"locked\":true");
    assertThat(COMMANDS)
        .containsExactly(
            "PUT " + target.id() + " enabled=false", "POST " + target.id() + " logout");
    assertThat(call("GET", "/api/users/me", target.token()).statusCode()).isEqualTo(401);
    assertThat(search(admin, target.email()).body()).contains("\"locked\":true");
    assertThat(activity(target)).containsExactly("ACCOUNT_LOCKED");

    assertThat(lock(admin, target, true).statusCode()).isEqualTo(200);
    assertThat(lock(admin, target, false).body()).contains("\"locked\":false");
    assertThat(activity(target)).contains("ACCOUNT_UNLOCKED");
  }

  @Test
  void changingARoleUpdatesTheDirectoryAndRejectsTheOldToken() {
    var root = person("SUPER_ADMIN");
    var target = person("USER");

    var granted = grant(root, target, "ADMIN");

    assertThat(granted.body()).contains("\"roleLevel\":\"ADMIN\"");
    assertThat(COMMANDS).containsExactly("POST " + target.id() + " grant ADMIN");
    assertThat(call("GET", "/api/users/me", target.token()).statusCode()).isEqualTo(401);
    assertThat(revoke(root, target, "ADMIN").body()).contains("\"roleLevel\":\"USER\"");
    assertThat(activity(target)).contains("ROLE_GRANTED", "ROLE_REVOKED");
  }

  @Test
  void rejectsAnUnknownAccountRoleOrBody() {
    var admin = person("ADMIN");
    var target = person("USER");

    assertThat(call("PUT", USERS + "/" + UUID.randomUUID() + "/roles/MODERATOR", admin.token())
            .statusCode())
        .isEqualTo(404);
    for (String role : List.of("USER", "OWNER")) {
      var response = grant(admin, target, role);
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(response.body()).contains("\"field\":\"role\"");
    }
    var response = send("PUT", USERS + "/" + target.id() + "/status", admin.token(), "{}");
    assertThat(response.statusCode()).isEqualTo(400);
  }

  @Test
  void reportsAKeycloakOutageAndSucceedsOnRetry() {
    var admin = person("ADMIN");
    var target = person("USER");
    keycloakDown = true;

    var failed = lock(admin, target, true);

    assertThat(failed.statusCode()).isEqualTo(503);
    assertThat(failed.body()).contains("DEPENDENCY_UNAVAILABLE");
    assertThat(audit("LOCK")).containsExactly(Map.entry("FAILED", 1L));
    keycloakDown = false;
    assertThat(lock(admin, target, true).statusCode()).isEqualTo(200);
  }

  /** F-01, EC-005: Keycloak đã đổi nhưng ghi database thất bại. */
  @ParameterizedTest
  @MethodSource("changes")
  void aDatabaseFailureStillEndsTokensAndIsAudited(String action, String method, String path,
      String body) {
    var root = person("SUPER_ADMIN");
    var target = person("USER");
    var url = USERS + "/" + target.id() + path;
    jdbc.execute(
        "create function fail_update() returns trigger language plpgsql as "
            + "$$ begin raise exception 'test'; end $$");
    jdbc.execute(
        "create trigger fail_update before update on users "
            + "for each row execute function fail_update()");
    try {
      var failed = send(method, url, root.token(), body);

      assertThat(failed.statusCode()).as(failed.body()).isEqualTo(503);
      assertThat(failed.body()).contains("DEPENDENCY_UNAVAILABLE");
      assertThat(audit(action)).containsExactly(Map.entry("FAILED", 1L));
      assertThat(call("GET", "/api/users/me", target.token()).statusCode()).isEqualTo(401);
    } finally {
      jdbc.execute("drop trigger fail_update on users");
      jdbc.execute("drop function fail_update()");
    }
    assertThat(send(method, url, root.token(), body).statusCode()).isEqualTo(200);
  }

  static Stream<Arguments> changes() {
    return Stream.of(
        Arguments.of("LOCK", "PUT", "/status", "{\"locked\":true}"),
        Arguments.of("GRANT_ROLE", "PUT", "/roles/MODERATOR", ""));
  }

  /** F-02: tài khoản có ở Keycloak nhưng chưa từng mở app nên không có trong danh bạ. */
  @Test
  void anAccountThatNeverOpenedTheAppCanStillBeManaged() {
    var admin = person("ADMIN");
    UUID id = UUID.randomUUID();
    ROLES.put(id, "USER");
    var target = new Person(id, null, null);

    var locked = lock(admin, target, true);
    var granted = grant(admin, target, "MODERATOR");

    assertThat(locked.statusCode()).as(locked.body()).isEqualTo(200);
    assertThat(locked.body()).contains("\"locked\":true", "\"roleLevel\":\"USER\"");
    assertThat(granted.statusCode()).as(granted.body()).isEqualTo(200);
    assertThat(granted.body()).contains("\"roleLevel\":\"MODERATOR\"", "\"locked\":null");
    assertThat(audit("LOCK")).containsExactly(Map.entry("SUCCESS", 1L));
    assertThat(audit("GRANT_ROLE")).containsExactly(Map.entry("SUCCESS", 1L));
  }

  @Test
  void writesNoSecretOrEmailToTheLog(CapturedOutput output) {
    var admin = person("ADMIN");
    var target = person("USER");
    search(admin, target.email());
    lock(admin, target, true);
    keycloakDown = true;
    lock(admin, target, false);

    assertThat(output.getAll())
        .doesNotContain(admin.token(), target.token(), "test-secret", "admin-token")
        .doesNotContain(admin.email(), target.email());
  }

  private HttpResponse<String> search(Person actor, String q) {
    return call("GET", USERS + "?q=" + q, actor.token());
  }

  private HttpResponse<String> lock(Person actor, Person target, boolean locked) {
    return send(
        "PUT",
        USERS + "/" + target.id() + "/status",
        actor.token(),
        "{\"locked\":" + locked + "}");
  }

  private HttpResponse<String> grant(Person actor, Person target, String role) {
    return call("PUT", USERS + "/" + target.id() + "/roles/" + role, actor.token());
  }

  private HttpResponse<String> revoke(Person actor, Person target, String role) {
    return call("DELETE", USERS + "/" + target.id() + "/roles/" + role, actor.token());
  }

  private Map<String, Long> audit(String action) {
    var result = new java.util.HashMap<String, Long>();
    jdbc.query(
        "select result, count(*) from audit_entries where action = ? group by result",
        row -> {
          result.put(row.getString(1), row.getLong(2));
        },
        action);
    return result;
  }

  private List<String> activity(Person person) {
    return jdbc.queryForList(
        "select type from activity_entries where user_id = ?", String.class, person.id());
  }

  private static HttpServer keycloak() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext("/", AdminIntegrationTest::answer);
      server.start();
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void answer(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    String method = exchange.getRequestMethod();
    String sent = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    if (path.endsWith("/token")) {
      reply(exchange, 200, "{\"access_token\":\"admin-token\",\"token_type\":\"Bearer\",\"expires_in\":60}");
      return;
    }
    if (keycloakDown) {
      reply(exchange, 500, "{}");
      return;
    }
    String[] parts = path.substring(path.indexOf("/users/") + 7).split("/");
    UUID id = UUID.fromString(parts[0]);
    String level = ROLES.get(id);
    if (level == null) {
      reply(exchange, 404, "{}");
    } else if (path.endsWith("/role-mappings/realm/composite")) {
      reply(exchange, 200, roles(LEVELS.subList(0, LEVELS.indexOf(level) + 1)));
    } else if (path.endsWith("/role-mappings/realm/available")) {
      reply(exchange, 200, roles(LEVELS.subList(LEVELS.indexOf(level) + 1, LEVELS.size())));
    } else if (path.endsWith("/role-mappings/realm") && method.equals("GET")) {
      reply(exchange, 200, roles(List.of(level)));
    } else if (path.endsWith("/role-mappings/realm")) {
      String role = sent.replaceAll("(?s).*\"name\"\\s*:\\s*\"([A-Z_]+)\".*", "$1");
      boolean grant = method.equals("POST");
      COMMANDS.add(method + " " + id + (grant ? " grant " : " revoke ") + role);
      ROLES.put(id, grant ? role : "USER");
      reply(exchange, 204, "");
    } else if (path.endsWith("/logout")) {
      COMMANDS.add("POST " + id + " logout");
      reply(exchange, 204, "");
    } else if (method.equals("GET")) {
      reply(exchange, 200, "{\"id\":\"" + id + "\",\"enabled\":true,\"firstName\":\"An\"}");
    } else {
      assertThat(sent).contains("\"firstName\":\"An\"");
      COMMANDS.add("PUT " + id + " enabled=" + sent.contains("\"enabled\":true"));
      reply(exchange, 204, "");
    }
  }

  private static String roles(List<String> names) {
    return names.stream()
        .map(name -> "{\"id\":\"id-" + name + "\",\"name\":\"" + name + "\"}")
        .toList()
        .toString();
  }

  private static void reply(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
    if (status != 204) {
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
