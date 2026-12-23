package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Registry không có instance nào của service. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      // Netty của context đã đóng ở lớp test trước còn kêu; không liên quan request.
      "logging.level.io.netty.util.concurrent.DefaultPromise.rejectedExecution=off"
    })
@Import(ApiGatewayApplicationTests.TestKeys.class)
@ExtendWith(OutputCaptureExtension.class)
class NoInstanceTests {

  @DynamicPropertySource
  static void redis(DynamicPropertyRegistry registry) {
    registry.add("spring.data.redis.host", () -> ApiGatewayApplicationTests.REDIS.getHost());
    registry.add(
        "spring.data.redis.port", () -> ApiGatewayApplicationTests.REDIS.getMappedPort(6379));
  }

  @LocalServerPort int port;

  @Test
  void answers503AndLogsOneShortLine(CapturedOutput output) throws Exception {
    String token = ApiGatewayApplicationTests.token();

    for (int i = 0; i < 20; i++) {
      DownstreamDownTests.assertUnavailable(
          ApiGatewayApplicationTests.send(port, "GET", "/api/users/me", token));
    }

    assertThat(output.getAll().lines().filter(line -> line.contains("WARN")))
        .filteredOn(line -> line.contains("user-service"))
        .singleElement()
        .asString()
        .contains("Không gọi được user-service");
    assertThat(output).doesNotContain("\tat ");
  }
}
