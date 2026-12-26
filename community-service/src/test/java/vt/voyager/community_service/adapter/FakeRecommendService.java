package vt.voyager.community_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API tìm và đề xuất của recommend-service. Chỉ mục giả không lọc gì: trả mọi thứ test đặt vào, nên quyền xem
 * và phần kiểm từ phải do community-service làm.
 */
class FakeRecommendService {
  record Entry(UUID id, Instant createdAt) {}

  record Tag(String tag, long people) {}

  record Call(String path, String authorization, JsonNode body) {}

  final List<Entry> posts = new CopyOnWriteArrayList<>();
  final List<Tag> hashtags = new CopyOnWriteArrayList<>();
  final List<Tag> trending = new CopyOnWriteArrayList<>();
  /** Câu trả lời của API đề xuất, đúng thứ tự. */
  final List<UUID> recommended = new CopyOnWriteArrayList<>();
  final List<Call> calls = Collections.synchronizedList(new ArrayList<>());

  /** Khác 0 thì mọi lời gọi trả mã này. */
  volatile int status;

  volatile long delayMillis;

  /** Chỉ API đề xuất chậm; tìm bài và hashtag vẫn trả ngay. */
  volatile long rankingDelayMillis;

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpServer server;

  FakeRecommendService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/internal/search/", this::answer);
    server.createContext("/internal/recommendations/", this::answer);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void recover() {
    status = 0;
    delayMillis = 0;
    rankingDelayMillis = 0;
    posts.clear();
    hashtags.clear();
    trending.clear();
    recommended.clear();
    calls.clear();
  }

  private void answer(HttpExchange exchange) throws IOException {
    var path = exchange.getRequestURI().getPath();
    var body = json.readTree(exchange.getRequestBody().readAllBytes());
    calls.add(
        new Call(path, exchange.getRequestHeaders().getFirst("Authorization"), body));
    try {
      Thread.sleep(
          path.startsWith("/internal/recommendations/")
              ? Math.max(delayMillis, rankingDelayMillis)
              : delayMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    if (status != 0) {
      reply(exchange, status, "{}");
      return;
    }
    if (path.startsWith("/internal/recommendations/")) {
      reply(exchange, 200, json.writeValueAsString(Map.of("postIds", recommended)));
      return;
    }
    Object items =
        path.endsWith("/posts")
            ? page(body)
            : tags(path.endsWith("/trending") ? trending : hashtags, body);
    reply(exchange, 200, json.writeValueAsString(Map.of("items", items)));
  }

  /** Mới nhất trước, sau vị trí đã cho. */
  private List<Map<String, String>> page(JsonNode body) {
    var order =
        Comparator.comparing(Entry::createdAt).thenComparing(it -> it.id().toString()).reversed();
    var after = body.path("after");
    var from =
        after.isNull()
            ? null
            : new Entry(
                UUID.fromString(after.path("id").asString()),
                Instant.parse(after.path("createdAt").asString()));
    return posts.stream()
        .sorted(order)
        .filter(it -> from == null || order.compare(it, from) > 0)
        .limit(body.path("size").asInt())
        .map(it -> Map.of("id", it.id().toString(), "createdAt", it.createdAt().toString()))
        .toList();
  }

  private static List<Tag> tags(List<Tag> all, JsonNode body) {
    var excluded = body.path("excludedTags").valueStream().map(JsonNode::asString).toList();
    var prefix = body.path("prefix").asString("");
    return all.stream()
        .filter(it -> it.tag().startsWith(prefix) && !excluded.contains(it.tag()))
        .limit(body.path("size").asInt())
        .toList();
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
