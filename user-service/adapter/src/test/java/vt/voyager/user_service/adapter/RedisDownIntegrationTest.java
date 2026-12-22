package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** TC-004, EC-008: Redis ngừng. */
@TestPropertySource(properties = {"spring.data.redis.port=1", "spring.data.redis.timeout=500ms"})
class RedisDownIntegrationTest extends ApiTestSupport {

  private final String token = sessionToken(UUID.randomUUID(), "sid-1");

  @Test
  void ordinaryRequestsStillWork() {
    assertThat(call("GET", "/api/users/me", token).statusCode()).isEqualTo(200);
  }

  @Test
  void adminAiAndLogoutAreRefused() {
    for (var target :
        new String[][] {
          {"GET", "/api/admin/users"},
          {"GET", "/api/ai/users/" + UUID.randomUUID() + "/profile"},
          {"POST", "/api/users/me/logout"}
        }) {
      var response = call(target[0], target[1], token);
      assertThat(response.statusCode()).as(target[1]).isEqualTo(503);
      assertThat(response.body()).contains("\"code\":\"DEPENDENCY_UNAVAILABLE\"");
    }
  }
}
