package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.concurrent.CompletionException;
import java.util.stream.IntStream;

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

  /** TC-032: place-service tắt thì GET Place công khai vẫn nhận 503 có mã, không phải 401. */
  @Test
  void placeReadsAnswer503WithoutAToken() throws Exception {
    DownstreamDownTests.assertUnavailable(
        ApiGatewayApplicationTests.send(port, "GET", "/api/places", null));
  }

  /** Route /ws dùng dạng lb:ws://, khác các route HTTP. */
  @Test
  void answersAWebSocketHandshakeWith503AndOneShortLine(CapturedOutput output) {
    var statuses =
        IntStream.range(0, 20).mapToObj(i -> handshake()).toList();

    assertThat(statuses).containsOnly(503);
    assertThat(output.getAll().lines().filter(line -> line.contains("WARN")))
        .filteredOn(line -> line.contains("notification-service"))
        .singleElement()
        .asString()
        .contains("Không gọi được notification-service");
    assertThat(output).doesNotContain("\tat ", "bi-mat", "ERROR");
  }

  /** Mã HTTP khi xin mở /ws; 101 là gateway đã nhận. */
  private int handshake() {
    try {
      HttpClient.newHttpClient()
          .newWebSocketBuilder()
          .header("Origin", "http://localhost:5173")
          .buildAsync(
              URI.create("ws://localhost:" + port + "/ws?ticket=bi-mat"), new WebSocket.Listener() {})
          .join()
          .abort();
      return 101;
    } catch (CompletionException e) {
      return ((WebSocketHandshakeException) e.getCause()).getResponse().statusCode();
    }
  }
}
