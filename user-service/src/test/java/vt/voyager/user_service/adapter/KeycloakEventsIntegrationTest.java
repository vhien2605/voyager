package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import vt.voyager.user_service.adapter.inbound.scheduler.CredentialChangeJob;

/** TC-006: đổi mật khẩu ở Keycloak thì token cũ bị chặn. Keycloak được giả lập. */
class KeycloakEventsIntegrationTest extends ApiTestSupport {

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static final UUID CHANGED = UUID.randomUUID();
  static final List<String> REQUESTS = new ArrayList<>();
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

  @Autowired CredentialChangeJob job;

  @Test
  void rejectsTokensIssuedBeforeAPasswordChangeOnly() {
    String changed = sessionToken(CHANGED, "sid-a");
    String other = sessionToken(UUID.randomUUID(), "sid-b");

    job.run();

    assertThat(call("GET", "/api/users/me", changed).statusCode()).isEqualTo(401);
    assertThat(call("GET", "/api/users/me", other).statusCode()).isEqualTo(200);
    assertThat(REQUESTS)
        .anyMatch(r -> r.contains("client_secret=test-secret"))
        .anyMatch(r -> r.startsWith("Bearer admin-token /admin/realms/voyager/events?"));
  }

  private static HttpServer keycloak() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            String body;
            if (exchange.getRequestURI().getPath().endsWith("/token")) {
              REQUESTS.add(new String(exchange.getRequestBody().readAllBytes()));
              body = "{\"access_token\":\"admin-token\",\"token_type\":\"Bearer\",\"expires_in\":60}";
            } else {
              REQUESTS.add(
                  exchange.getRequestHeaders().getFirst("Authorization")
                      + " "
                      + exchange.getRequestURI());
              long now = Instant.now().toEpochMilli();
              body =
                  "[{\"time\":"
                      + now
                      + ",\"type\":\"UPDATE_CREDENTIAL\",\"userId\":\""
                      + CHANGED
                      + "\",\"details\":{\"credential_type\":\"password\"}},"
                      + "{\"time\":"
                      + now
                      + ",\"type\":\"UPDATE_CREDENTIAL\",\"userId\":\""
                      + UUID.randomUUID()
                      + "\",\"details\":{\"credential_type\":\"otp\"}}]";
            }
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
