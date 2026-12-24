package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.port.AccountAdminPort;
import vt.voyager.user_service.domain.value.UserId;

/** Token client credentials và giới hạn thời gian của mọi lời gọi Keycloak (S-02). */
class KeycloakClientIntegrationTest extends ApiTestSupport {

  /** Đọc tối đa 5 giây, cộng dư cho máy chậm. */
  private static final Duration LIMIT = Duration.ofSeconds(8);

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static final AtomicInteger ISSUED = new AtomicInteger();
  static volatile String rejected;
  static volatile boolean tokenHangs;
  static volatile boolean apiHangs;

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

  @Autowired AccountAdminPort accounts;

  @BeforeEach
  void answering() {
    tokenHangs = false;
    apiHangs = false;
    rejected = null;
  }

  @Test
  void oneTokenServesManyCalls() {
    read();
    int issued = ISSUED.get();

    read();
    read();

    assertThat(ISSUED.get()).isEqualTo(issued);
  }

  @Test
  void aRejectedTokenIsDroppedSoTheNextCallRecovers() {
    read();
    rejected = "token-" + ISSUED.get();

    assertThatThrownBy(this::read).isInstanceOf(IdentityProviderUnavailableException.class);
    read();
  }

  @Test
  void aTokenEndpointThatNeverAnswersEndsWithinTheLimit() {
    dropTheCachedToken();
    tokenHangs = true;

    assertTimeoutPreemptively(
        LIMIT,
        () ->
            assertThatThrownBy(this::read)
                .isInstanceOf(IdentityProviderUnavailableException.class));
  }

  @Test
  void anAdminApiThatNeverAnswersEndsWithinTheLimit() {
    apiHangs = true;

    assertTimeoutPreemptively(
        LIMIT,
        () ->
            assertThatThrownBy(this::read)
                .isInstanceOf(IdentityProviderUnavailableException.class));
  }

  @Test
  void theOAuth2ClientAddsNoLoginPage() {
    assertThat(call("GET", "/login", null).statusCode()).isEqualTo(401);
    assertThat(call("GET", "/oauth2/authorization/keycloak", null).statusCode()).isEqualTo(401);
  }

  private void read() {
    assertThat(accounts.roleLevel(new UserId(UUID.randomUUID()))).isPresent();
  }

  private void dropTheCachedToken() {
    read();
    rejected = "token-" + ISSUED.get();
    assertThatThrownBy(this::read).isInstanceOf(IdentityProviderUnavailableException.class);
  }

  private static FakeKeycloak keycloak() {
    return new FakeKeycloak(
        exchange -> {
          if (exchange.getRequestURI().getPath().endsWith("/token")) {
            if (tokenHangs) {
              KEYCLOAK.hang();
              return;
            }
            FakeKeycloak.reply(
                exchange, 200, FakeKeycloak.token("token-" + ISSUED.incrementAndGet(), 300));
          } else if (apiHangs) {
            KEYCLOAK.hang();
          } else if (("Bearer " + rejected)
              .equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            FakeKeycloak.reply(exchange, 401, "{}");
          } else {
            FakeKeycloak.reply(exchange, 200, "[{\"id\":\"1\",\"name\":\"USER\"}]");
          }
        });
  }
}
