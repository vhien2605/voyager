package vt.voyager.notification_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** API nội bộ của user-service và điểm cấp token của Keycloak, cùng một cổng. */
class FakeUserService {
  final Map<String, String> names = new ConcurrentHashMap<>();
  final List<String> authorizations = java.util.Collections.synchronizedList(new ArrayList<>());
  final AtomicInteger calls = new AtomicInteger();
  final AtomicInteger tokens = new AtomicInteger();
  volatile boolean down;
  private final HttpServer server;

  FakeUserService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext(
        "/realms/voyager/protocol/openid-connect/token",
        exchange -> {
          tokens.incrementAndGet();
          reply(exchange, 200, "{\"access_token\":\"service-token\",\"expires_in\":300}");
        });
    server.createContext("/internal/users/summaries", this::summaries);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void name(UUID user, String displayName) {
    names.put(user.toString(), displayName);
  }

  private void summaries(HttpExchange exchange) throws IOException {
    calls.incrementAndGet();
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    if (down) {
      reply(exchange, 503, "{}");
      return;
    }
    var found = new ArrayList<String>();
    for (String id : exchange.getRequestURI().getQuery().replace("ids=", "").split("[,&]")) {
      if (names.containsKey(id)) {
        found.add(
            "{\"userId\":\"%s\",\"username\":\"u_%s\",\"displayName\":\"%s\",\"avatar\":{\"url512\":null,\"url128\":null}}"
                .formatted(id, id.substring(0, 8), names.get(id)));
      }
    }
    reply(exchange, 200, "[" + String.join(",", found) + "]");
  }

  private static void reply(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (var out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
