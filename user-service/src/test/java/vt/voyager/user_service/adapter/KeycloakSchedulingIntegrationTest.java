package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** S-02: job đọc Keycloak bị treo không được giữ luôn thread của outbox relay. */
// Context này chạy job liên tục; để lại thì nó lấy mất outbox của lớp test khác.
@DirtiesContext
class KeycloakSchedulingIntegrationTest extends ApiTestSupport {

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final CountDownLatch HANGING = new CountDownLatch(1);
  static final FakeKeycloak KEYCLOAK = keycloak();

  static {
    REDIS.start();
    RABBIT.start();
  }

  @DynamicPropertySource
  static void keycloakProperties(DynamicPropertyRegistry registry) {
    registry.add("voyager.keycloak.base-url", () -> KEYCLOAK.url());
    registry.add("voyager.keycloak.client-secret", () -> "test-secret");
    registry.add("voyager.keycloak.poll-interval", () -> "200ms");
    registry.add("voyager.outbox.poll-interval", () -> "200ms");
  }

  @AfterAll
  static void stop() {
    KEYCLOAK.stop();
  }

  @Autowired JdbcTemplate jdbc;

  @Test
  void theRelayStillPublishesWhileAKeycloakJobHangs() throws Exception {
    assertThat(HANGING.await(10, TimeUnit.SECONDS)).isTrue();
    UUID id = UUID.randomUUID();
    // Ghi thẳng vào bảng nên chỉ vòng quét định kỳ phát được.
    jdbc.update(
        "insert into outbox_events (event_id, type, payload, created_at)"
            + " values (?, 'test.event', '{}', now())",
        id);

    var limit = Instant.now().plus(Duration.ofSeconds(3));
    while (!published(id) && Instant.now().isBefore(limit)) {
      Thread.sleep(50);
    }

    assertThat(published(id)).isTrue();
  }

  private boolean published(UUID id) {
    return jdbc.queryForObject(
        "select published_at is not null from outbox_events where event_id = ?",
        Boolean.class,
        id);
  }

  private static FakeKeycloak keycloak() {
    return new FakeKeycloak(
        exchange -> {
          if (exchange.getRequestURI().getPath().endsWith("/token")) {
            FakeKeycloak.reply(exchange, 200, FakeKeycloak.token("admin-token", 300));
          } else {
            HANGING.countDown();
            KEYCLOAK.hang();
          }
        });
  }
}
