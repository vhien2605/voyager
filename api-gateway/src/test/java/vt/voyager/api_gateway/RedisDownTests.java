package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** TC-004 ở gateway: Redis ngừng. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      "spring.data.redis.port=1",
      "spring.data.redis.timeout=500ms"
    })
@Import(ApiGatewayApplicationTests.TestKeys.class)
class RedisDownTests {

  @DynamicPropertySource
  static void userServiceInstance(DynamicPropertyRegistry registry) {
    ApiGatewayApplicationTests.userServiceInstance(registry);
  }

  @LocalServerPort int port;

  @Test
  void listensOnTheLoopbackOnly(@Value("${server.address:}") String address) {
    assertThat(address).isEqualTo("127.0.0.1");
  }

  @Test
  void letsOrdinaryRequestsThroughButRefusesAdminAiAndLogout() throws Exception {
    String token = ApiGatewayApplicationTests.token();

    assertThat(status("GET", "/api/users/me", token)).isEqualTo(200);
    assertThat(status("GET", "/api/admin/users", token)).isEqualTo(503);
    assertThat(status("GET", "/api/%61dmin/users", token)).isEqualTo(503);
    assertThat(status("GET", "/api/%61i/users/1/profile", token)).isEqualTo(503);
    assertThat(status("GET", "/api/ai/users/1/profile", token)).isEqualTo(503);
    assertThat(status("POST", "/api/users/me/logout", token)).isEqualTo(503);
  }

  /** TC-023 (M17): gỡ nội dung cần biết vai trò còn hiệu lực; bài viết còn lại như chat. */
  @Test
  void refusesModerationButLetsTheRestOfThePostsThrough() throws Exception {
    String token = ApiGatewayApplicationTests.token();

    assertThat(status("DELETE", "/api/moderation/posts/1", token)).isEqualTo(503);
    assertThat(status("DELETE", "/api/moderation/comments/1", token)).isEqualTo(503);
    assertThat(status("DELETE", "/api/moderation/reviews/1", token)).isEqualTo(503);
    assertThat(status("DELETE", "/api/%6Doderation/posts/1", token)).isEqualTo(503);
    for (String path : ApiGatewayApplicationTests.POST_PATHS) {
      if (!path.startsWith("/api/moderation/")) {
        assertThat(status("GET", path, token)).as(path).isEqualTo(200);
      }
    }
    assertThat(status("GET", "/api/conversations", token)).isEqualTo(200);
  }

  int status(String method, String path, String token) throws Exception {
    return ApiGatewayApplicationTests.send(port, method, path, token).statusCode();
  }
}
