package vt.voyager.trip_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Endpoint token của Keycloak cho client credentials; mỗi lần xin cấp một token mới. */
public class FakeKeycloakToken {
  public static final String PATH = "/realms/voyager/protocol/openid-connect/token";

  public final AtomicInteger calls = new AtomicInteger();
  /** Khác 0 thì trả mã lỗi này. */
  public volatile int status;
  private final HttpServer server;

  public FakeKeycloakToken() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext(PATH, this::token);
    server.start();
  }

  public String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void reset() {
    status = 0;
  }

  /** Token đang dùng: {@code service-token-<n>}. */
  public String current() {
    return "service-token-" + calls.get();
  }

  private void token(HttpExchange exchange) throws IOException {
    exchange.getRequestBody().readAllBytes();
    if (status != 0) {
      FakePlaceService.reply(exchange, status, "{\"error\":\"server_error\"}");
      return;
    }
    int n = calls.incrementAndGet();
    FakePlaceService.reply(
        exchange,
        200,
        "{\"access_token\":\"service-token-%d\",\"token_type\":\"Bearer\",\"expires_in\":3600}"
            .formatted(n));
  }
}
