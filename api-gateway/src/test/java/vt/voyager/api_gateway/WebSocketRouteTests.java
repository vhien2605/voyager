package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.websocketx.ContinuationWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PongWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import java.nio.charset.StandardCharsets;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import reactor.netty.http.server.WebsocketServerSpec;

/** /ws đi qua gateway không cần token; notification-service tự kiểm vé và Origin. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "eureka.client.enabled=false")
@Import(ApiGatewayApplicationTests.TestKeys.class)
class WebSocketRouteTests {

  static final LinkedBlockingQueue<String> HANDSHAKES = new LinkedBlockingQueue<>();
  static final LinkedBlockingQueue<String> PONGS = new LinkedBlockingQueue<>();
  private static final String LARGE = "x".repeat(200 * 1024);
  static final DisposableServer NOTIFICATIONS = notifications();

  @DynamicPropertySource
  static void instances(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.cloud.discovery.client.simple.instances.notification-service[0].uri",
        () -> "http://localhost:" + NOTIFICATIONS.port());
    registry.add(
        "spring.data.redis.host", () -> ApiGatewayApplicationTests.REDIS.getHost());
    registry.add(
        "spring.data.redis.port", () -> ApiGatewayApplicationTests.REDIS.getMappedPort(6379));
  }

  @LocalServerPort int port;

  @Test
  void forwardsTheUpgradeWithoutATokenAndCarriesTheCloseCodeBack() throws Exception {
    var client = new Client(true);

    open("/ws?ticket=ve-cua-toi", client);

    assertThat(HANDSHAKES.poll(5, TimeUnit.SECONDS))
        .isEqualTo("/ws?ticket=ve-cua-toi http://localhost:5173 null");
    // Ping của service phải tới trình duyệt và pong quay về, nếu không tab chết không bị phát hiện.
    assertThat(PONGS.poll(5, TimeUnit.SECONDS)).isEqualTo("tu-service");
    client.socket.sendText("dong", true);
    assertThat(client.closed.get(5, TimeUnit.SECONDS)).isEqualTo(4401);
  }

  @Test
  void aClientThatStopsReadingDoesNotAnswerPings() throws Exception {
    PONGS.clear();
    var client = new Client(false);

    open("/ws?ticket=khong-doc", client);

    assertThat(PONGS.poll(2, TimeUnit.SECONDS)).isNull();
    client.socket.abort();
  }

  /** presence.snapshot của người có nhiều bạn online lớn hơn 64 KB; Tomcat còn gửi nó thành mảnh. */
  @Test
  void aTextMessageOver64KilobytesReachesTheClientIntact() throws Exception {
    for (String path : List.of("/ws?ticket=tin-lon", "/ws?ticket=tin-manh")) {
      var client = new Client(true);

      open(path, client);

      assertThat(client.message.get(5, TimeUnit.SECONDS)).as(path).isEqualTo(LARGE);
      // Gateway trả 101 trước khi nối xuống service, nên chỉ dọn hàng đợi sau khi đã nhận tin.
      HANDSHAKES.clear();
      client.socket.abort();
    }
  }

  @Test
  void theOtherPathsKeepTheirRules() throws Exception {
    assertThat(status("/api/notifications", null)).isEqualTo(401);
    assertThat(status("/internal/users/summaries", ApiGatewayApplicationTests.token()))
        .isEqualTo(404);
  }

  private int status(String path, String token) throws Exception {
    return ApiGatewayApplicationTests.send(port, "GET", path, token).statusCode();
  }

  private void open(String path, Client client) throws Exception {
    client.socket =
        HttpClient.newHttpClient()
            .newWebSocketBuilder()
            .header("Origin", "http://localhost:5173")
            .connectTimeout(Duration.ofSeconds(5))
            .buildAsync(URI.create("ws://localhost:" + port + path), client)
            .get(5, TimeUnit.SECONDS);
  }

  static class Client implements WebSocket.Listener {
    private final boolean reading;
    final CompletableFuture<Integer> closed = new CompletableFuture<>();
    final CompletableFuture<String> message = new CompletableFuture<>();
    private final StringBuilder parts = new StringBuilder();
    WebSocket socket;

    Client(boolean reading) {
      this.reading = reading;
    }

    @Override
    public void onOpen(WebSocket socket) {
      if (reading) {
        socket.request(Long.MAX_VALUE);
      }
    }

    @Override
    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
      parts.append(data);
      if (last) {
        message.complete(parts.toString());
      }
      return null;
    }

    @Override
    public void onError(WebSocket socket, Throwable error) {
      message.completeExceptionally(error);
    }

    @Override
    public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
      closed.complete(code);
      message.completeExceptionally(new IllegalStateException("đóng " + code));
      return null;
    }
  }

  private static List<WebSocketFrame> frames(int size) {
    var parts = new ArrayList<WebSocketFrame>();
    for (int start = 0; start < LARGE.length(); start += size) {
      int end = Math.min(start + size, LARGE.length());
      var content = Unpooled.copiedBuffer(LARGE.substring(start, end), StandardCharsets.UTF_8);
      parts.add(
          start == 0
              ? new TextWebSocketFrame(end == LARGE.length(), 0, content)
              : new ContinuationWebSocketFrame(end == LARGE.length(), 0, content));
    }
    return parts;
  }

  /** notification-service giả: ping ngay khi mở, đóng 4401 khi nhận tin. */
  private static DisposableServer notifications() {
    return HttpServer.create()
        .host("localhost")
        .port(0)
        .handle(
            (request, response) -> {
              HANDSHAKES.add(
                  request.uri()
                      + " "
                      + request.requestHeaders().get("Origin")
                      + " "
                      + request.requestHeaders().get("Authorization"));
              return response.sendWebsocket(
                  (in, out) -> {
                    // Đọc tới khi kết nối đóng; huỷ luồng nhận sớm sẽ làm đứt kết nối.
                    var frames =
                        in.receiveFrames()
                            .concatMap(
                                frame -> {
                                  if (frame instanceof PongWebSocketFrame) {
                                    PONGS.add(frame.content().toString(StandardCharsets.UTF_8));
                                  }
                                  return frame instanceof TextWebSocketFrame
                                      ? out.sendClose(4401, "revoked")
                                      : Mono.<Void>empty();
                                });
                    var ping =
                        out.sendObject(
                                Mono.just(
                                    new PingWebSocketFrame(
                                        Unpooled.copiedBuffer(
                                            "tu-service".getBytes()))))
                            .then();
                    if (request.uri().contains("tin-")) {
                      var size = request.uri().contains("tin-manh") ? 8 * 1024 : LARGE.length();
                      return Flux.merge(out.sendObject(Flux.fromIterable(frames(size))).then(), frames);
                    }
                    return Flux.merge(ping, frames);
                  },
                  WebsocketServerSpec.builder().build());
            })
        .bindNow();
  }
}
