package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;

/** S-07: Keycloak quyết định email; hồ sơ phải theo kịp và không bị token cũ ghi ngược. */
@ExtendWith(OutputCaptureExtension.class)
class EmailSyncIntegrationTest extends ApiTestSupport {
  private static final int ROUNDS = 50;

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  /** Email hiện tại ở Keycloak giả; không có trong đây là tài khoản đã xoá. */
  static final Map<UUID, String> EMAILS = new ConcurrentHashMap<>();

  static final AtomicInteger LOOKUPS = new AtomicInteger();
  static volatile boolean down;
  static volatile JdbcTemplate database;
  static final AtomicInteger OPEN_TRANSACTIONS = new AtomicInteger();
  static final FakeKeycloak KEYCLOAK = keycloak();

  static {
    REDIS.start();
  }

  @DynamicPropertySource
  static void keycloakProperties(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", () -> KEYCLOAK.url());
    registry.add("voyager.keycloak.client-secret", () -> "test-secret");
    registry.add("voyager.keycloak.poll-interval", () -> "1h");
  }

  @AfterAll
  static void stop() {
    KEYCLOAK.stop();
  }

  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void reset() {
    down = false;
    database = jdbc;
  }

  @Test
  void aMatchingEmailNeedsNoKeycloakCall() {
    var an = account();
    int before = LOOKUPS.get();

    assertThat(me(an, address(an)).statusCode()).isEqualTo(200);

    assertThat(LOOKUPS.get()).isEqualTo(before);
  }

  @Test
  void aChangedEmailIsStoredAndAnOlderTokenCannotPutTheOldOneBack(CapturedOutput output) {
    var an = account();
    String old = address(an);
    String changed = move(an);
    OPEN_TRANSACTIONS.set(0);

    assertThat(me(an, changed).body()).contains("\"email\":\"" + changed + "\"");
    assertThat(me(an, old).body()).contains("\"email\":\"" + changed + "\"");

    assertThat(stored(an)).isEqualTo(changed);
    assertThat(OPEN_TRANSACTIONS.get()).isZero();
    assertThat(output.getAll()).doesNotContain(old, changed);
  }

  @Test
  void theProfileStillReadsWithTheStoredEmailWhenKeycloakIsDown() {
    var an = account();
    String old = address(an);
    String changed = move(an);
    down = true;

    var response = me(an, changed);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("\"email\":\"" + old + "\"");
  }

  @Test
  void aNewAccountCanTakeAnAddressAStaleProfileStillHolds() {
    var former = account();
    String freed = address(former);
    String next = move(former);
    var newcomer = UUID.randomUUID();
    EMAILS.put(newcomer, freed);

    var response = me(newcomer, freed);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(stored(newcomer)).isEqualTo(freed);
    assertThat(stored(former)).isEqualTo(next);
  }

  @Test
  void aChainOfStaleProfilesIsRepairedTogether() {
    var first = account();
    var second = account();
    String wanted = address(second);
    String middle = address(first);
    String last = move(first);
    EMAILS.put(second, middle);
    var newcomer = UUID.randomUUID();
    EMAILS.put(newcomer, wanted);

    assertThat(me(newcomer, wanted).statusCode()).isEqualTo(200);

    assertThat(stored(second)).isEqualTo(middle);
    assertThat(stored(first)).isEqualTo(last);
  }

  @Test
  void theAddressOfADeletedAccountIsReleased() {
    var gone = account();
    String freed = address(gone);
    EMAILS.remove(gone);
    var newcomer = UUID.randomUUID();
    EMAILS.put(newcomer, freed);

    assertThat(me(newcomer, freed).statusCode()).isEqualTo(200);

    assertThat(stored(newcomer)).isEqualTo(freed);
    assertThat(stored(gone)).isEqualTo(gone + "@invalid");
  }

  @Test
  void anAddressAnotherAccountStillOwnsIsNotTaken() {
    var owner = account();
    var other = UUID.randomUUID();
    EMAILS.put(other, address(owner));

    // Keycloak vẫn nói người kia giữ địa chỉ này nên không lấy của họ.
    assertThat(me(other, address(owner)).statusCode()).isEqualTo(409);
    assertThat(stored(owner)).isEqualTo(address(owner));
  }

  @Test
  void twoUsersSwappingAddressesBothReadTheirNewOne() throws Exception {
    var an = account();
    var binh = account();
    for (int round = 0; round < ROUNDS; round++) {
      String one = address(an);
      String two = address(binh);
      EMAILS.put(an, two);
      EMAILS.put(binh, one);

      List<HttpResponse<String>> answers = together(List.of(() -> me(an, two), () -> me(binh, one)));

      assertThat(answers).extracting(HttpResponse::statusCode).containsExactly(200, 200);
      assertThat(stored(an)).isEqualTo(two);
      assertThat(stored(binh)).isEqualTo(one);
    }
  }

  @Test
  void parallelFirstRequestsForAFreedAddressAllSucceed() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var former = account();
      String freed = address(former);
      String next = move(former);
      var newcomer = UUID.randomUUID();
      EMAILS.put(newcomer, freed);

      List<HttpResponse<String>> answers = together(List.of(() -> me(newcomer, freed), () -> me(newcomer, freed)));

      assertThat(answers).extracting(HttpResponse::statusCode).containsExactly(200, 200);
      assertThat(stored(newcomer)).isEqualTo(freed);
      assertThat(stored(former)).isEqualTo(next);
    }
  }

  @Test
  void savingTheFormMeanwhileNeverPutsTheOldEmailBack() throws Exception {
    var an = account();
    for (int round = 0; round < ROUNDS; round++) {
      String changed = move(an);
      int version = round;

      List<HttpResponse<String>> answers =
          together(
              List.of(
                  () -> me(an, changed),
                  () ->
                      send(
                          "PUT",
                          "/api/users/me",
                          userToken(an, changed),
                          "{\"displayName\":\"A" + version + "\",\"language\":\"vi\",\"currency\":\"VND\","
                              + "\"version\":"
                              + version
                              + "}")));

      assertThat(answers).extracting(HttpResponse::statusCode).containsExactly(200, 200);
      assertThat(stored(an)).isEqualTo(changed);
    }
  }

  /** Tài khoản đã mở app một lần. */
  private UUID account() {
    UUID id = UUID.randomUUID();
    EMAILS.put(id, "a-" + id + "@example.test");
    assertThat(me(id, address(id)).statusCode()).isEqualTo(200);
    return id;
  }

  private static String address(UUID id) {
    return EMAILS.get(id);
  }

  private static String move(UUID id) {
    String next = UUID.randomUUID() + "@example.test";
    EMAILS.put(id, next);
    return next;
  }

  private static String userToken(UUID id, String email) {
    return token(id, email, KEY, List.of("USER"), 300);
  }

  private HttpResponse<String> me(UUID id, String email) {
    return call("GET", "/api/users/me", userToken(id, email));
  }

  private String stored(UUID id) {
    return jdbc.queryForObject("select email from users where user_id = ?", String.class, id);
  }

  private static FakeKeycloak keycloak() {
    return new FakeKeycloak(
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          if (path.endsWith("/token")) {
            FakeKeycloak.reply(exchange, 200, FakeKeycloak.token("admin-token", 300));
            return;
          }
          LOOKUPS.incrementAndGet();
          OPEN_TRANSACTIONS.accumulateAndGet(
              database.queryForObject(
                  "select count(*) from pg_stat_activity where datname = current_database()"
                      + " and state = 'idle in transaction'",
                  Integer.class),
              Math::max);
          UUID id = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
          if (down) {
            FakeKeycloak.reply(exchange, 500, "{}");
          } else if (!EMAILS.containsKey(id)) {
            FakeKeycloak.reply(exchange, 404, "{}");
          } else {
            FakeKeycloak.reply(
                exchange, 200, "{\"id\":\"%s\",\"email\":\"%s\"}".formatted(id, EMAILS.get(id)));
          }
        });
  }
}
