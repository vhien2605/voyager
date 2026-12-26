package vt.voyager.community_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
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
  final List<String> authorizations = Collections.synchronizedList(new ArrayList<>());
  final AtomicInteger summaryCalls = new AtomicInteger();
  /** Số id nhiều nhất trong một lời hỏi tên. */
  final AtomicInteger largestSummary = new AtomicInteger();
  final AtomicInteger messageableCalls = new AtomicInteger();
  final AtomicInteger tokens = new AtomicInteger();
  /** Số lần gọi API nội bộ kế tiếp bị trả {@link #rejection}. */
  final AtomicInteger rejections = new AtomicInteger();
  volatile int rejection = 401;

  final AtomicInteger circleCalls = new AtomicInteger();

  volatile boolean down;
  /** Chỉ API tên hỏng. */
  volatile boolean summariesDown;
  /** Khác 0 thì API Circle trả mã này. */
  volatile int circleStatus;
  /** Khác null thì API Circle trả đúng chuỗi này. */
  volatile String circleBody;
  volatile long circleDelayMillis;
  volatile boolean tokenDown;
  volatile long tokenDelayMillis;
  volatile long delayMillis;

  /** Sở thích và công tắc cho bảng tin, theo người; không đặt thì bật, chưa chọn gì. */
  final Map<String, String> profiles = new ConcurrentHashMap<>();
  /** Khác 0 thì API sở thích trả mã này. */
  volatile int profileStatus;
  volatile long profileDelayMillis;

  private final Set<String> friends = ConcurrentHashMap.newKeySet();
  private final Set<String> blocks = ConcurrentHashMap.newKeySet();
  private final Set<String> follows = ConcurrentHashMap.newKeySet();
  private final Map<String, Gate> circleGates = new ConcurrentHashMap<>();
  private final Set<String> locked = ConcurrentHashMap.newKeySet();
  private final Map<String, Gate> gates = new ConcurrentHashMap<>();
  private final HttpServer server;

  /** Giữ đúng một câu trả lời messageable hoặc Circle: nội dung chốt lúc hỏi, gửi về khi được thả. */
  record Gate(CountDownLatch asked, CountDownLatch release) {}

  FakeUserService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/realms/voyager/protocol/openid-connect/token", this::token);
    server.createContext("/internal/users/", this::feedProfile);
    server.createContext("/internal/users/summaries", this::summaries);
    server.createContext("/internal/social/users/", this::messageable);
    server.createContext("/internal/users/locked", this::lockedUsers);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void name(UUID user, String displayName) {
    names.put(user.toString(), displayName);
  }

  void befriend(UUID one, UUID other) {
    blocks.remove(one + ">" + other);
    blocks.remove(other + ">" + one);
    friends.add(one + ">" + other);
    friends.add(other + ">" + one);
  }

  void unfriend(UUID one, UUID other) {
    friends.remove(one + ">" + other);
    friends.remove(other + ">" + one);
  }

  void block(UUID blocker, UUID blocked) {
    unfriend(blocker, blocked);
    blocks.add(blocker + ">" + blocked);
  }

  void follow(UUID follower, UUID followee) {
    follows.add(follower + ">" + followee);
  }

  void unfollow(UUID follower, UUID followee) {
    follows.remove(follower + ">" + followee);
  }

  Gate holdCircle(UUID user) {
    var gate = new Gate(new CountDownLatch(1), new CountDownLatch(1));
    circleGates.put(user.toString(), gate);
    return gate;
  }

  void unlockAll() {
    locked.clear();
  }

  void unlock(UUID user) {
    locked.remove(user.toString());
  }

  void lock(UUID user) {
    locked.add(user.toString());
  }

  Gate hold(UUID user) {
    var gate = new Gate(new CountDownLatch(1), new CountDownLatch(1));
    gates.put(user.toString(), gate);
    return gate;
  }

  void recover() {
    down = false;
    tokenDown = false;
    tokenDelayMillis = 0;
    delayMillis = 0;
    rejections.set(0);
    rejection = 401;
    gates.values().forEach(it -> it.release().countDown());
    gates.clear();
    circleGates.values().forEach(it -> it.release().countDown());
    circleGates.clear();
    summariesDown = false;
    circleStatus = 0;
    circleBody = null;
    circleDelayMillis = 0;
    profiles.clear();
    profileStatus = 0;
    profileDelayMillis = 0;
  }

  void profile(UUID user, List<String> interests, List<String> styles, boolean personalized) {
    profiles.put(
        user.toString(),
        "{\"interests\":%s,\"styles\":%s,\"personalized\":%s}"
            .formatted(array(interests), array(styles), personalized));
  }

  private void feedProfile(HttpExchange exchange) throws IOException {
    if (refused(exchange)) {
      return;
    }
    var path = exchange.getRequestURI().getPath().split("/");
    if (path.length != 5 || !path[4].equals("feed-profile")) {
      reply(exchange, 404, "{}");
      return;
    }
    sleep(profileDelayMillis);
    if (profileStatus != 0) {
      reply(exchange, profileStatus, "{}");
      return;
    }
    reply(
        exchange,
        200,
        profiles.getOrDefault(
            path[3], "{\"interests\":[],\"styles\":[],\"personalized\":true}"));
  }

  private void lockedUsers(HttpExchange exchange) throws IOException {
    if (!refused(exchange)) {
      reply(exchange, 200, "{\"ids\":" + array(List.copyOf(locked)) + "}");
    }
  }

  private void token(HttpExchange exchange) throws IOException {
    tokens.incrementAndGet();
    sleep(tokenDelayMillis);
    if (tokenDown) {
      reply(exchange, 500, "{}");
      return;
    }
    reply(
        exchange,
        200,
        "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}");
  }

  private void circle(HttpExchange exchange, String user) throws IOException {
    circleCalls.incrementAndGet();
    if (refused(exchange)) {
      return;
    }
    var blocked = new ArrayList<>(targets(blocks, user));
    blocks.stream()
        .filter(it -> it.endsWith(">" + user))
        .forEach(it -> blocked.add(it.substring(0, it.indexOf('>'))));
    // Như user-service: hai danh sách đầu không có người bị khoá.
    String body =
        "{\"friendIds\":%s,\"followingIds\":%s,\"blockedIds\":%s}"
            .formatted(
                array(targets(friends, user).stream().filter(it -> !locked.contains(it)).toList()),
                array(targets(follows, user).stream().filter(it -> !locked.contains(it)).toList()),
                array(blocked));
    var gate = circleGates.remove(user);
    if (gate != null) {
      gate.asked().countDown();
      try {
        gate.release().await(10, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    sleep(circleDelayMillis);
    if (circleStatus != 0) {
      reply(exchange, circleStatus, "{}");
      return;
    }
    reply(exchange, 200, circleBody != null ? circleBody : body);
  }

  private static List<String> targets(Set<String> pairs, String user) {
    return pairs.stream()
        .filter(it -> it.startsWith(user + ">"))
        .map(it -> it.substring(it.indexOf('>') + 1))
        .toList();
  }

  private static String array(List<String> ids) {
    return ids.stream().map(it -> "\"" + it + "\"").collect(Collectors.joining(",", "[", "]"));
  }

  private void messageable(HttpExchange exchange) throws IOException {
    String route = exchange.getRequestURI().getPath();
    if (route.endsWith("/circle")) {
      circle(exchange, route.split("/")[4]);
      return;
    }
    messageableCalls.incrementAndGet();
    if (refused(exchange)) {
      return;
    }
    String path = exchange.getRequestURI().getPath();
    if (!path.endsWith("/messageable")) {
      reply(exchange, 404, "{}");
      return;
    }
    String user = path.split("/")[4];
    var entries = new ArrayList<String>();
    for (String id : ids(exchange)) {
      boolean allowed =
          friends.contains(user + ">" + id) && !locked.contains(user) && !locked.contains(id);
      entries.add(
          "{\"userId\":\"%s\",\"allowed\":%s,\"blockedByMe\":%s}"
              .formatted(id, allowed, blocks.contains(user + ">" + id)));
    }
    var gate = gates.remove(user);
    if (gate != null) {
      gate.asked().countDown();
      try {
        gate.release().await(10, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    sleep(delayMillis);
    reply(exchange, 200, "[" + String.join(",", entries) + "]");
  }

  private void summaries(HttpExchange exchange) throws IOException {
    summaryCalls.incrementAndGet();
    if (summariesDown) {
      reply(exchange, 503, "{}");
      return;
    }
    if (refused(exchange)) {
      return;
    }
    sleep(delayMillis);
    var found = new ArrayList<String>();
    largestSummary.accumulateAndGet(ids(exchange).length, Math::max);
    for (String id : ids(exchange)) {
      if (names.containsKey(id) && !locked.contains(id)) {
        found.add(
            ("{\"userId\":\"%s\",\"username\":\"u_%s\",\"displayName\":\"%s\","
                    + "\"avatar\":{\"url512\":\"/a/512\",\"url128\":\"/a/128\"}}")
                .formatted(id, id.substring(0, 8), names.get(id)));
      }
    }
    reply(exchange, 200, "[" + String.join(",", found) + "]");
  }

  private static String[] ids(HttpExchange exchange) {
    return exchange.getRequestURI().getQuery().replace("ids=", "").split("[,&]");
  }

  private boolean refused(HttpExchange exchange) throws IOException {
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    if (down) {
      reply(exchange, 503, "{}");
    } else if (rejections.getAndUpdate(it -> Math.max(0, it - 1)) > 0) {
      reply(exchange, rejection, "{}");
    } else {
      return false;
    }
    return true;
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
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
