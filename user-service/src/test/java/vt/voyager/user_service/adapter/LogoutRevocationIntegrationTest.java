package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import vt.voyager.user_service.adapter.inbound.scheduler.CredentialChangeJob;

/** S-04, NFR-004: đăng xuất trên trang Keycloak thì token của phiên đó bị chặn. */
class LogoutRevocationIntegrationTest extends ApiTestSupport {

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static final UUID USER = UUID.randomUUID();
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

  @Autowired CredentialChangeJob job;

  @Test
  void rejectsOnlyTheSessionThatLoggedOut() {
    String loggedOut = sessionToken(USER, "sid-out");
    String other = sessionToken(USER, "sid-other");
    String longAgo = sessionToken(USER, "sid-old");
    assertThat(me(loggedOut)).isEqualTo(200);

    // Đọc lại cùng một sự kiện cho cùng một kết quả.
    job.run();
    job.run();

    assertThat(me(loggedOut)).isEqualTo(401);
    assertThat(me(other)).isEqualTo(200);
    // Token của sự kiện đã quá cũ thì đã hết hạn, không cần ghi Redis.
    assertThat(me(longAgo)).isEqualTo(200);
  }

  private int me(String token) {
    return call("GET", "/api/users/me", token).statusCode();
  }

  private static String logout(String sessionId, long secondsAgo) {
    return "{\"time\":%d,\"type\":\"LOGOUT\",\"userId\":\"%s\",\"sessionId\":\"%s\"}"
        .formatted(Instant.now().minusSeconds(secondsAgo).toEpochMilli(), USER, sessionId);
  }

  private static FakeKeycloak keycloak() {
    return new FakeKeycloak(
        exchange -> {
          if (exchange.getRequestURI().getPath().endsWith("/token")) {
            FakeKeycloak.reply(exchange, 200, FakeKeycloak.token("admin-token", 300));
          } else if (exchange.getRequestURI().getQuery().contains("type=LOGOUT")) {
            FakeKeycloak.reply(
                exchange, 200, "[" + logout("sid-out", 10) + "," + logout("sid-old", 900) + "]");
          } else {
            FakeKeycloak.reply(exchange, 200, "[]");
          }
        });
  }
}
