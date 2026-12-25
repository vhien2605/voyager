package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** RabbitMQ, Redis, user-service và Keycloak đều chưa chạy: service vẫn khởi động và đọc được. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "voyager.media-link.secret=" + HttpTestSupport.LINK_SECRET,
      "voyager.keycloak.base-url=http://localhost:1",
      "spring.rabbitmq.port=1",
      "spring.data.redis.port=1"
    })
@Import(HttpTestSupport.TestKeys.class)
@DirtiesContext
class StartupWithoutDependenciesTest extends HttpTestSupport {

  @ServiceConnection
  static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:16-alpine");

  static {
    DATABASE.start();
  }

  @Test
  void theServiceStartsAndAnswers() {
    var a = member();

    assertThat(view(a, UUID.randomUUID().toString()).statusCode()).isEqualTo(404);
    var open = open(a, UUID.randomUUID());
    assertThat(open.statusCode()).isEqualTo(503);
    assertThat(code(open)).isEqualTo("DEPENDENCY_UNAVAILABLE");
  }
}
