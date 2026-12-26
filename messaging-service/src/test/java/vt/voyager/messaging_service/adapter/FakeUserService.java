package vt.voyager.messaging_service.adapter;

import com.mongodb.client.MongoCollection;
import org.bson.Document;
import java.util.function.Predicate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.text.Normalizer;
import java.time.Instant;
import tools.jackson.databind.json.JsonMapper;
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

/**
 * API nội bộ của user-service, community-service, recommend-service và điểm cấp token của Keycloak,
 * cùng một cổng.
 */
class FakeUserService {
  private static final JsonMapper JSON = JsonMapper.builder().build();
  final Map<String, String> names = new ConcurrentHashMap<>();
  final List<String> authorizations = Collections.synchronizedList(new ArrayList<>());
  final AtomicInteger summaryCalls = new AtomicInteger();
  /** Số id nhiều nhất trong một lời hỏi tên. */
  final AtomicInteger largestSummary = new AtomicInteger();
  final AtomicInteger messageableCalls = new AtomicInteger();
  final AtomicInteger tokens = new AtomicInteger();
  /** Số lần gọi API nội bộ kế tiếp bị trả 401. */
  final AtomicInteger rejections = new AtomicInteger();

  final AtomicInteger circleCalls = new AtomicInteger();

  /** Collection messages của test: bản sao để tìm được dựng từ đây. */
  volatile MongoCollection<Document> indexed;

  private volatile List<Document> frozen;
  volatile boolean indexDown;
  volatile long indexDelayMillis;
  /** Khác 0 thì API bài gốc trả mã này. */
  volatile int postStatus;

  volatile long postDelayMillis;
  private final Map<UUID, Post> posts = new ConcurrentHashMap<>();

  private record Post(UUID original, Predicate<UUID> visible) {}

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
    server.createContext("/internal/users/summaries", this::summaries);
    server.createContext("/internal/social/users/", this::messageable);
    server.createContext("/internal/posts/", this::original);
    server.createContext("/internal/search/messages", this::search);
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

  Gate holdCircle(UUID user) {
    var gate = new Gate(new CountDownLatch(1), new CountDownLatch(1));
    circleGates.put(user.toString(), gate);
    return gate;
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

  /** Một bài của community-service: bài gốc của nó, và ai xem được chính bài này. */
  void post(UUID id, UUID original, Predicate<UUID> visible) {
    posts.put(id, new Post(original, visible));
  }

  void removePost(UUID id) {
    posts.remove(id);
  }

  /** Bản sao để tìm ngừng cập nhật: thu hồi, rời nhóm về sau nó không biết. */
  void freezeIndex() {
    frozen = textMessages();
  }

  void recover() {
    frozen = null;
    indexDown = false;
    indexDelayMillis = 0;
    postStatus = 0;
    postDelayMillis = 0;
    down = false;
    tokenDown = false;
    tokenDelayMillis = 0;
    delayMillis = 0;
    rejections.set(0);
    gates.values().forEach(it -> it.release().countDown());
    gates.clear();
    circleGates.values().forEach(it -> it.release().countDown());
    circleGates.clear();
    summariesDown = false;
    circleStatus = 0;
    circleBody = null;
    circleDelayMillis = 0;
  }

  private void original(HttpExchange exchange) throws IOException {
    // down và rejections là của user-service: ở đây chỉ ghi lại token.
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    sleep(postDelayMillis);
    if (postStatus != 0) {
      reply(exchange, postStatus, "{}");
      return;
    }
    var asked = UUID.fromString(exchange.getRequestURI().getPath().split("/")[3]);
    var viewer = UUID.fromString(exchange.getRequestURI().getQuery().replace("viewerId=", ""));
    var post = posts.get(asked);
    var original = post == null ? null : posts.get(post.original());
    if (original == null || !post.visible().test(viewer) || !original.visible().test(viewer)) {
      reply(exchange, 404, "{\"code\":\"POST_UNAVAILABLE\"}");
      return;
    }
    reply(exchange, 200, "{\"postId\":\"%s\"}".formatted(post.original()));
  }

  private List<Document> textMessages() {
    return indexed
        .find(new Document("kind", "TEXT").append("content.text", new Document("$gt", "")))
        .into(new ArrayList<>());
  }

  /** Như recommend-service: khớp chuỗi con không kể hoa thường và dấu, mới nhất đứng trước. */
  private void search(HttpExchange exchange) throws IOException {
    // down và rejections là của user-service: ở đây chỉ ghi lại token.
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    sleep(indexDelayMillis);
    if (indexDown) {
      reply(exchange, 503, "{}");
      return;
    }
    var request = JSON.readTree(exchange.getRequestBody().readAllBytes());
    var query = fold(request.path("query").asString());
    var scope = new HashSet<String>();
    request.path("conversationIds").forEach(it -> scope.add(it.asString()));
    var after = request.path("after");
    // Chuỗi của uuid xếp như byte của nó.
    Comparator<Hit> newestFirst =
        Comparator.comparing(Hit::sentAt)
            .thenComparing(Hit::conversationId)
            .thenComparingLong(Hit::seq)
            .reversed();
    var last =
        after.isObject()
            ? new Hit(
                Instant.parse(after.path("sentAt").asString()),
                after.path("conversationId").asString(),
                after.path("seq").asLong())
            : null;
    var snapshot = frozen;
    var items =
        (snapshot == null ? textMessages() : snapshot)
            .stream()
                .filter(it -> scope.contains(it.get("conversationId").toString()))
                .filter(
                    it -> fold(it.get("content", Document.class).getString("text")).contains(query))
                .map(
                    it ->
                        new Hit(
                            it.getDate("sentAt").toInstant(),
                            it.get("conversationId").toString(),
                            ((Number) it.get("seq")).longValue()))
                .filter(it -> last == null || newestFirst.compare(it, last) > 0)
                .sorted(newestFirst)
                .limit(request.path("size").asInt())
                .map(
                    it ->
                        "{\"conversationId\":\"%s\",\"seq\":%d,\"sentAt\":\"%s\"}"
                            .formatted(it.conversationId(), it.seq(), it.sentAt()))
                .collect(Collectors.joining(",", "{\"items\":[", "]}"));
    reply(exchange, 200, items);
  }

  private record Hit(Instant sentAt, String conversationId, long seq) {}

  private static String fold(String text) {
    return Normalizer.normalize(text, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT)
        .replace('đ', 'd');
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
      reply(exchange, 401, "{}");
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
