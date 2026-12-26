package vt.voyager.user_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API tìm người của recommend-service, kèm chỗ cấp token của Keycloak. */
class FakeRecommendService {
  record Call(JsonNode body, String authorization) {}

  final List<Call> calls = new CopyOnWriteArrayList<>();
  final List<String> tokenRequests = new CopyOnWriteArrayList<>();
  /** Mã trả về cho mọi lời gọi, chưa cắt trang. */
  volatile List<UUID> ids = List.of();
  volatile int status = 200;
  volatile long delayMillis;
  /** Khác null thì trả nguyên chuỗi này. */
  volatile String body;

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpServer server;

  FakeRecommendService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/internal/search/people", this::search);
    server.createContext("/realms/voyager/protocol/openid-connect/token", this::token);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void reset() {
    calls.clear();
    ids = List.of();
    status = 200;
    delayMillis = 0;
    body = null;
  }

  private void token(HttpExchange exchange) throws IOException {
    tokenRequests.add(
        new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    reply(
        exchange,
        200,
        json.writeValueAsString(
            Map.of("access_token", "t", "token_type", "Bearer", "expires_in", 300)));
  }

  private void search(HttpExchange exchange) throws IOException {
    JsonNode request = json.readTree(exchange.getRequestBody().readAllBytes());
    calls.add(new Call(request, exchange.getRequestHeaders().getFirst("Authorization")));
    try {
      Thread.sleep(delayMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    var page = new ArrayList<>(ids);
    int from = Math.min(request.path("from").asInt(), page.size());
    int to = Math.min(from + request.path("size").asInt(), page.size());
    reply(
        exchange,
        status,
        body != null
            ? body
            : json.writeValueAsString(Map.of("userIds", page.subList(from, to))));
  }

  private static void reply(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (var out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
