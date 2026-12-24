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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/** API nội bộ của user-service và điểm cấp token của Keycloak, cùng một cổng. */
class FakeUserService {
  final Map<String, String> names = new ConcurrentHashMap<>();
  final List<String> authorizations = java.util.Collections.synchronizedList(new ArrayList<>());
  final AtomicInteger calls = new AtomicInteger();
  final AtomicInteger tokens = new AtomicInteger();
  volatile boolean down;
  /** Số lần gọi API nội bộ kế tiếp bị trả 401, như token đã cấp không còn được nhận. */
  final AtomicInteger rejections = new AtomicInteger();
  volatile boolean tokenDown;
  volatile long tokenDelayMillis;
  final Map<String, Set<String>> friends = new ConcurrentHashMap<>();
  final AtomicInteger friendCalls = new AtomicInteger();
  final AtomicInteger inFlight = new AtomicInteger();
  final AtomicInteger maxInFlight = new AtomicInteger();
  volatile long friendDelayMillis;
  /** Giữ câu trả lời summaries, như user-service treo. */
  volatile long summaryDelayMillis;
  final AtomicInteger summaryInFlight = new AtomicInteger();
  final AtomicInteger maxSummaryInFlight = new AtomicInteger();
  private final Map<String, Gate> gates = new ConcurrentHashMap<>();

  /** Giữ đúng một câu trả lời friend-ids: nội dung chốt lúc hỏi, gửi về khi được thả. */
  record Gate(CountDownLatch asked, CountDownLatch release) {}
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
          try {
            Thread.sleep(tokenDelayMillis);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          if (tokenDown) {
            reply(exchange, 500, "{}");
            return;
          }
          reply(
              exchange,
              200,
              "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}");
        });
    server.createContext("/internal/users/summaries", this::summaries);
    server.createContext("/internal/social/users/", this::friendIds);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void name(UUID user, String displayName) {
    names.put(user.toString(), displayName);
  }

  void befriend(UUID one, UUID other) {
    friendsOf(one.toString()).add(other.toString());
    friendsOf(other.toString()).add(one.toString());
  }

  void unfriend(UUID one, UUID other) {
    friendsOf(one.toString()).remove(other.toString());
    friendsOf(other.toString()).remove(one.toString());
  }

  Gate hold(UUID user) {
    var gate = new Gate(new CountDownLatch(1), new CountDownLatch(1));
    gates.put(user.toString(), gate);
    return gate;
  }

  private Set<String> friendsOf(String user) {
    return friends.computeIfAbsent(user, key -> ConcurrentHashMap.newKeySet());
  }

  private void friendIds(HttpExchange exchange) throws IOException {
    friendCalls.incrementAndGet();
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
    try {
      String user = exchange.getRequestURI().getPath().split("/")[4];
      if (refused(exchange)) {
        return;
      }
      String answer =
          friendsOf(user).stream()
              .map(it -> "\"" + it + "\"")
              .collect(Collectors.joining(",", "[", "]"));
      var gate = gates.remove(user);
      if (gate != null) {
        gate.asked().countDown();
        gate.release().await(10, TimeUnit.SECONDS);
      }
      Thread.sleep(friendDelayMillis);
      reply(exchange, 200, answer);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      inFlight.decrementAndGet();
    }
  }

  private void summaries(HttpExchange exchange) throws IOException {
    calls.incrementAndGet();
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    if (refused(exchange)) {
      return;
    }
    maxSummaryInFlight.accumulateAndGet(summaryInFlight.incrementAndGet(), Math::max);
    try {
      Thread.sleep(summaryDelayMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      summaryInFlight.decrementAndGet();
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

  private boolean refused(HttpExchange exchange) throws IOException {
    if (down) {
      reply(exchange, 503, "{}");
    } else if (rejections.getAndUpdate(it -> Math.max(0, it - 1)) > 0) {
      reply(exchange, 401, "{}");
    } else {
      return false;
    }
    return true;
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
