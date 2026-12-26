package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Service phía sau ngừng: 503, một dòng log ngắn; lỗi khác giữ nguyên. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      // Netty của context đã đóng ở lớp test trước còn kêu; không liên quan request.
      "logging.level.io.netty.util.concurrent.DefaultPromise.rejectedExecution=off"
    })
@Import({ApiGatewayApplicationTests.TestKeys.class, DownstreamDownTests.Bug.class})
@ExtendWith(OutputCaptureExtension.class)
// Mỗi ca một context để việc giãn log không lan sang ca sau.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class DownstreamDownTests {

  private static final String UNAVAILABLE = "{\"status\":503,\"code\":\"DEPENDENCY_UNAVAILABLE\"}";
  private static final String WARNING = "Không gọi được ";
  static final ServerSocket USERS = users();

  @TestConfiguration
  static class Bug {
    /** Lỗi lập trình giả trong gateway. */
    @Bean
    GlobalFilter buggyFilter() {
      return (exchange, chain) -> {
        if (exchange.getRequest().getPath().value().equals("/api/bug")) {
          throw new IllegalStateException("loi-that-cua-gateway");
        }
        return chain.filter(exchange);
      };
    }
  }

  @DynamicPropertySource
  static void instances(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
        () -> "http://localhost:" + USERS.getLocalPort());
    // Cổng 1 không ai nghe: kết nối bị từ chối.
    registry.add(
        "spring.cloud.discovery.client.simple.instances.notification-service[0].uri",
        () -> "http://localhost:1");
    registry.add(
        "spring.cloud.discovery.client.simple.instances.community-service[0].uri",
        () -> "http://localhost:1");
    registry.add(
        "spring.cloud.discovery.client.simple.instances.messaging-service[0].uri",
        () -> "http://localhost:1");
    registry.add("spring.data.redis.host", () -> ApiGatewayApplicationTests.REDIS.getHost());
    registry.add(
        "spring.data.redis.port", () -> ApiGatewayApplicationTests.REDIS.getMappedPort(6379));
  }

  @LocalServerPort int port;

  @Test
  void answers503AndLogsOneShortLineWhenTheConnectionIsRefused(CapturedOutput output)
      throws Exception {
    String token = ApiGatewayApplicationTests.token();

    for (int i = 0; i < 20; i++) {
      assertUnavailable(get("/api/notifications?ticket=bi-mat", token));
    }

    assertThat(output.getAll().lines().filter(line -> line.contains(WARNING)))
        .singleElement()
        .asString()
        .contains("WARN", "notification-service");
    assertThat(output).doesNotContain("\tat ", "bi-mat", token);
  }

  @Test
  void answers503WhenMessagingServiceIsDown(CapturedOutput output) throws Exception {
    assertUnavailable(get("/api/conversations/direct", ApiGatewayApplicationTests.token()));

    assertThat(output).contains(WARNING + "messaging-service").doesNotContain("\tat ");
  }

  @Test
  void answers503ForPostsWhenCommunityServiceIsDown(CapturedOutput output) throws Exception {
    String token = ApiGatewayApplicationTests.token();

    for (String path : ApiGatewayApplicationTests.POST_PATHS) {
      assertUnavailable(get(path, token));
    }

    assertThat(output).contains(WARNING + "community-service").doesNotContain("\tat ");
  }

  @Test
  void answers503WhenTheConnectionIsClosedOrResetBeforeAResponse(CapturedOutput output)
      throws Exception {
    String token = ApiGatewayApplicationTests.token();

    int before = output.getAll().length();

    assertUnavailable(get("/api/close?ticket=bi-mat", token));
    assertUnavailable(get("/api/reset?ticket=bi-mat", token));

    assertThat(problemLines(output.getAll().substring(before)))
        .singleElement()
        .asString()
        .contains(WARNING + "user-service");
    assertThat(output).doesNotContain("\tat ", "bi-mat", token);
  }

  @Test
  void endsTheWebSocketWithoutFloodingTheLog(CapturedOutput output) throws Exception {
    int before = output.getAll().length();

    for (int i = 0; i < 5; i++) {
      var ended = new CompletableFuture<Void>();
      HttpClient.newHttpClient()
          .newWebSocketBuilder()
          .header("Origin", "http://localhost:5173")
          .buildAsync(
              URI.create("ws://localhost:" + port + "/ws?ticket=bi-mat"),
              new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
                  ended.complete(null);
                  return null;
                }

                @Override
                public void onError(WebSocket socket, Throwable error) {
                  ended.complete(null);
                }
              })
          .exceptionally(
              error -> {
                ended.complete(null);
                return null;
              });
      ended.get(5, TimeUnit.SECONDS);
    }
    Thread.sleep(500);

    // Gateway đã trả 101 nên chỉ cần: kết nối kết thúc và không dội log.
    String log = output.getAll().substring(before);
    assertThat(problemLines(log)).hasSizeLessThanOrEqualTo(1);
    assertThat(log).doesNotContain("\tat ", "bi-mat");
  }

  @Test
  void leavesOtherErrorsAlone(CapturedOutput output) throws Exception {
    String token = ApiGatewayApplicationTests.token();

    for (int status : new int[] {409, 500, 503}) {
      var response = get("/api/status/" + status, token);
      assertThat(response.statusCode()).isEqualTo(status);
      assertThat(response.body()).isEqualTo("cua-service");
    }
    assertThat(get("/khong-co", token).statusCode()).isEqualTo(404);
    assertThat(get("/api/notifications", null).statusCode()).isEqualTo(401);
    assertThat(output).doesNotContain(WARNING);
  }

  @Test
  void keepsAGatewayBugAs500WithItsStackTrace(CapturedOutput output) throws Exception {
    var response = get("/api/bug", ApiGatewayApplicationTests.token());

    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(output).contains("loi-that-cua-gateway", "\tat ");
  }

  @Test
  void logsAGatewayBugWithoutTheQueryString(CapturedOutput output) throws Exception {
    String token = ApiGatewayApplicationTests.token();

    var response = get("/api/bug?ticket=bi-mat", token);

    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(response.body()).contains("\"status\":500", "\"path\":\"/api/bug\"");
    assertThat(output).contains("500", "/api/bug", "loi-that-cua-gateway", "\tat ");
    assertThat(output).doesNotContain("bi-mat", token);
  }

  private static List<String> problemLines(String log) {
    return log.lines()
        .filter(line -> line.contains(" WARN ") || line.contains(" ERROR "))
        .filter(line -> !line.contains("TokenRevocationFilter"))
        .toList();
  }

  private HttpResponse<String> get(String path, String token) throws Exception {
    return ApiGatewayApplicationTests.send(port, "GET", path, token);
  }

  static void assertUnavailable(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(response.headers().firstValue("Content-Type")).contains("application/problem+json");
    assertThat(response.body()).isEqualTo(UNAVAILABLE);
  }

  /** user-service giả: theo đường dẫn mà đóng, reset hoặc trả mã lỗi của chính nó. */
  private static ServerSocket users() {
    try {
      var server = new ServerSocket(0, 50, InetAddress.getByName("localhost"));
      Thread.ofPlatform()
          .daemon()
          .start(
              () -> {
                while (!server.isClosed()) {
                  try (Socket socket = server.accept()) {
                    answer(socket);
                  } catch (IOException ignored) {
                    // Gateway đóng trước: bỏ qua.
                  }
                }
              });
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void answer(Socket socket) throws IOException {
    var head = new StringBuilder();
    var in = socket.getInputStream();
    for (int b; head.indexOf("\r\n\r\n") < 0 && (b = in.read()) >= 0; ) {
      head.append((char) b);
    }
    String path = head.toString().split("[ ?]")[1];
    if (path.equals("/api/reset")) {
      socket.setSoLinger(true, 0);
    } else if (path.startsWith("/api/status/")) {
      String status = path.substring("/api/status/".length());
      socket
          .getOutputStream()
          .write(
              ("HTTP/1.1 "
                      + status
                      + " X\r\nContent-Length: 11\r\nConnection: close\r\n\r\ncua-service")
                  .getBytes(StandardCharsets.UTF_8));
    }
  }
}
