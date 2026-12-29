package vt.voyager.place_service.adapter;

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
  final AtomicInteger summaryCalls = new AtomicInteger();
  final AtomicInteger circleCalls = new AtomicInteger();
  final AtomicInteger lockedCalls = new AtomicInteger();
  final AtomicInteger accessCalls = new AtomicInteger();

  private final Map<String, String> names = new ConcurrentHashMap<>();
  private final Set<String> blocks = ConcurrentHashMap.newKeySet();
  private final Set<String> locked = ConcurrentHashMap.newKeySet();
  private final Set<String> closed = ConcurrentHashMap.newKeySet();
  private final HttpServer server;

  volatile boolean down;
  volatile long delayMillis;
  private volatile Gate gate;

  /** Giữ câu trả lời kế tiếp của API nội bộ tới khi được thả. */
  record Gate(CountDownLatch asked, CountDownLatch release) {}

  FakeUserService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext(
        "/realms/voyager/protocol/openid-connect/token",
        exchange ->
            reply(
                exchange,
                200,
                "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}"));
    server.createContext("/internal/users/summaries", this::summaries);
    server.createContext("/internal/users/locked", this::lockedUsers);
    server.createContext("/internal/social/users/", this::circle);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void name(UUID user, String displayName) {
    names.put(user.toString(), displayName);
  }

  void block(UUID blocker, UUID blocked) {
    blocks.add(blocker + ">" + blocked);
  }

  void unblock(UUID blocker, UUID blocked) {
    blocks.remove(blocker + ">" + blocked);
  }

  /** Hồ sơ không cho người khác xem chi tiết. */
  void close(UUID owner) {
    closed.add(owner.toString());
  }

  void open(UUID owner) {
    closed.remove(owner.toString());
  }

  void lock(UUID user) {
    locked.add(user.toString());
  }

  void unlock(UUID user) {
    locked.remove(user.toString());
  }

  Gate hold() {
    gate = new Gate(new CountDownLatch(1), new CountDownLatch(1));
    return gate;
  }

  void reset() {
    down = false;
    delayMillis = 0;
    locked.clear();
    var held = gate;
    gate = null;
    if (held != null) {
      held.release().countDown();
    }
  }

  private void summaries(HttpExchange exchange) throws IOException {
    summaryCalls.incrementAndGet();
    if (refused(exchange)) {
      return;
    }
    var found = new ArrayList<String>();
    for (String id : exchange.getRequestURI().getQuery().replace("ids=", "").split("[,&]")) {
      if (names.containsKey(id) && !locked.contains(id)) {
        found.add(
            ("{\"userId\":\"%s\",\"username\":\"u_%s\",\"displayName\":\"%s\","
                    + "\"avatar\":{\"url512\":\"/a/512\",\"url128\":\"/a/128\"}}")
                .formatted(id, id.substring(0, 8), names.get(id)));
      }
    }
    reply(exchange, 200, "[" + String.join(",", found) + "]");
  }

  private void lockedUsers(HttpExchange exchange) throws IOException {
    lockedCalls.incrementAndGet();
    var answer = array(List.copyOf(locked));
    if (!refused(exchange)) {
      reply(exchange, 200, "{\"ids\":" + answer + "}");
    }
  }

  private void access(HttpExchange exchange) throws IOException {
    accessCalls.incrementAndGet();
    var path = exchange.getRequestURI().getPath().split("/");
    String viewer = path[4];
    String owner = path[6];
    boolean visible =
        !closed.contains(owner)
            && !locked.contains(owner)
            && !blocks.contains(viewer + ">" + owner)
            && !blocks.contains(owner + ">" + viewer);
    if (!refused(exchange)) {
      reply(exchange, 200, "{\"visible\":" + visible + "}");
    }
  }

  private void circle(HttpExchange exchange) throws IOException {
    if (exchange.getRequestURI().getPath().endsWith("/access")) {
      access(exchange);
      return;
    }
    circleCalls.incrementAndGet();
    String user = exchange.getRequestURI().getPath().split("/")[4];
    var blocked = new ArrayList<String>();
    for (var pair : blocks) {
      var sides = pair.split(">");
      if (sides[0].equals(user)) {
        blocked.add(sides[1]);
      } else if (sides[1].equals(user)) {
        blocked.add(sides[0]);
      }
    }
    if (!refused(exchange)) {
      reply(
          exchange,
          200,
          "{\"friendIds\":[],\"followingIds\":[],\"blockedIds\":" + array(blocked) + "}");
    }
  }

  private static String array(List<String> ids) {
    return ids.stream().map(it -> "\"" + it + "\"").collect(Collectors.joining(",", "[", "]"));
  }

  private boolean refused(HttpExchange exchange) throws IOException {
    var held = gate;
    if (held != null) {
      held.asked().countDown();
      try {
        held.release().await(10, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    try {
      Thread.sleep(delayMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    if (down) {
      reply(exchange, 503, "{}");
      return true;
    }
    return false;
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
