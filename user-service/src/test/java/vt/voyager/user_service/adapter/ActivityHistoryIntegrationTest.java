package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import vt.voyager.user_service.adapter.inbound.scheduler.ActivitySyncJob;

/** TC-017: lịch sử của chính mình, gồm cả sự kiện đọc từ Keycloak (được giả lập). */
class ActivityHistoryIntegrationTest extends ApiTestSupport {

  private static final String ACTIVITIES = "/api/users/me/activities";

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static final UUID USER = UUID.randomUUID();
  static final long NOW = Instant.now().toEpochMilli();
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

  @Autowired ActivitySyncJob job;
  @Autowired JdbcTemplate jdbc;

  private final String token = token(USER, KEY, List.of("USER"), 300);

  @BeforeEach
  void freshProfile() {
    call("GET", "/api/users/me", token);
    jdbc.update("delete from activity_entries");
  }

  @Test
  void showsAccountAndProfileEventsNewestFirstWithoutDuplicates() {
    send("PUT", "/api/users/me/consents/budget", token, "{\"enabled\":true}");

    job.run();
    job.run();

    var body = call("GET", ACTIVITIES, token).body();
    assertThat(types(body))
        .containsExactly(
            "CONSENT_CHANGED", "LOGOUT", "PASSWORD_RESET", "PASSWORD_CHANGED", "LOGIN");
    assertThat(body).contains("\"total\":5", "\"page\":0", "\"size\":20", "occurredAt");
  }

  @Test
  void pagesAndShowsNothingOfAnyoneElse() {
    job.run();

    var second = call("GET", ACTIVITIES + "?page=1&size=3", token).body();
    var stranger = token(UUID.randomUUID(), KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", stranger);

    assertThat(types(second)).containsExactly("LOGIN");
    assertThat(second).contains("\"total\":4");
    assertThat(call("GET", ACTIVITIES, stranger).body()).contains("\"total\":0", "\"items\":[]");
  }

  @ParameterizedTest
  @CsvSource({"size=20,200,", "size=100,200,", "size=101,400,size", "size=0,400,size",
      "page=-1,400,page"})
  void limitsThePageSize(String query, int status, String field) {
    var response = call("GET", ACTIVITIES + "?" + query, token);

    assertThat(response.statusCode()).isEqualTo(status);
    if (field != null) {
      assertThat(response.body()).contains("\"field\":\"" + field + "\"");
    }
  }

  private static List<String> types(String body) {
    return Pattern.compile("\"type\":\"([A-Z_]+)\"")
        .matcher(body)
        .results()
        .map(match -> match.group(1))
        .toList();
  }

  private static String event(String type, long ago, String user, String credential) {
    return "{\"time\":%d,\"type\":\"%s\",\"userId\":\"%s\",\"details\":{\"credential_type\":\"%s\"}}"
        .formatted(NOW - ago, type, user, credential);
  }

  /** Keycloak 26 phát cả UPDATE_PASSWORD và UPDATE_CREDENTIAL cho một lần đổi mật khẩu. */
  private static String events() {
    String me = USER.toString();
    return "["
        + String.join(
            ",",
            event("LOGOUT", 1_000, me, ""),
            event("RESET_PASSWORD", 2_000, me, ""),
            event("UPDATE_PASSWORD", 3_000, me, "password"),
            event("UPDATE_CREDENTIAL", 3_000, me, "password"),
            event("UPDATE_CREDENTIAL", 3_500, me, "otp"),
            event("LOGIN", 4_000, me, ""),
            // Người chưa từng mở app thì không có hồ sơ: bỏ qua.
            event("LOGIN", 5_000, UUID.randomUUID().toString(), ""))
        + "]";
  }

  private static HttpServer keycloak() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            String body =
                exchange.getRequestURI().getPath().endsWith("/token")
                    ? "{\"access_token\":\"admin-token\",\"token_type\":\"Bearer\",\"expires_in\":60}"
                    : events();
            byte[] bytes = body.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
