package vt.voyager.recommend_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API nội bộ về bài và hashtag của community-service. */
class FakeCommunityService {

  /** Một bài ở nguồn; mặc định là bài công khai đang hiện, chưa ai tương tác. */
  static class Post {
    UUID id = UUID.randomUUID();
    long version = 1;
    UUID authorId = UUID.randomUUID();
    Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    String visibility = "PUBLIC";
    boolean published = true;
    boolean broken;
    boolean shared;
    int people;
    String text = "";
    List<String> hashtags = List.of();
    String draftText;

    Post text(String value, String... tags) {
      text = value;
      hashtags = List.of(tags);
      return this;
    }
  }

  record Tag(String tag, int people, double score) {}

  final Map<UUID, Post> posts = new ConcurrentHashMap<>();
  final Map<String, Tag> tags = new ConcurrentHashMap<>();
  /** Lời gọi hỏi một trong các mã này treo quá hạn đọc. */
  final Set<UUID> hanging = ConcurrentHashMap.newKeySet();

  final AtomicInteger lookups = new AtomicInteger();
  final AtomicInteger largestLookup = new AtomicInteger();
  final AtomicInteger pages = new AtomicInteger();
  volatile boolean down;
  /** Số lời gọi kế tiếp bị trả 403, như khi token chưa có quyền vừa cấp. */
  final AtomicInteger forbidden = new AtomicInteger();
  /** Mỗi trang số người của hashtag trả lời chậm chừng này. */
  volatile long activityDelayMillis;
  /** Khác 0: trang đọc toàn bộ (bài hoặc hashtag) thứ này trở đi trả 500. */
  volatile int failFromPage;

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpServer server;

  FakeCommunityService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/internal/posts/copies", this::copies);
    server.createContext("/internal/hashtags/activity", this::activity);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void reset() {
    down = false;
    forbidden.set(0);
    activityDelayMillis = 0;
    failFromPage = 0;
    posts.clear();
    tags.clear();
    hanging.clear();
    lookups.set(0);
    largestLookup.set(0);
    pages.set(0);
  }

  Post add(Post post) {
    posts.put(post.id, post);
    return post;
  }

  void tag(String tag, int people, double score) {
    tags.put(tag, new Tag(tag, people, score));
  }

  private boolean failed(HttpExchange exchange, boolean page) throws IOException {
    if (forbidden.getAndUpdate(it -> Math.max(0, it - 1)) > 0) {
      reply(exchange, 403, Map.of());
      return true;
    }
    int number = page ? pages.incrementAndGet() : 0;
    boolean broken = down || failFromPage > 0 && page && number >= failFromPage;
    if (broken) {
      reply(exchange, down ? 503 : 500, Map.of());
    }
    return broken;
  }

  private void copies(HttpExchange exchange) throws IOException {
    if (exchange.getRequestMethod().equals("POST")) {
      lookup(exchange);
    } else {
      page(exchange);
    }
  }

  private void lookup(HttpExchange exchange) throws IOException {
    JsonNode ids = json.readTree(exchange.getRequestBody().readAllBytes()).required("ids");
    lookups.incrementAndGet();
    largestLookup.accumulateAndGet(ids.size(), Math::max);
    var found = new ArrayList<Map<String, Object>>();
    for (JsonNode it : ids) {
      var id = UUID.fromString(it.asString());
      if (hanging.contains(id)) {
        try {
          Thread.sleep(4_000);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
      var post = posts.get(id);
      if (post != null) {
        found.add(item(post));
      }
    }
    if (!failed(exchange, false)) {
      reply(exchange, 200, Map.of("items", found));
    }
  }

  private void page(HttpExchange exchange) throws IOException {
    var query = new HashMap<String, String>();
    for (String pair : exchange.getRequestURI().getRawQuery().split("&")) {
      var parts = pair.split("=", 2);
      query.put(parts[0], parts[1]);
    }
    if (failed(exchange, true)) {
      return;
    }
    String after = query.get("after");
    int limit = Integer.parseInt(query.get("limit"));
    var found =
        posts.values().stream()
            .filter(it -> after == null || it.id.toString().compareTo(after) > 0)
            .sorted(Comparator.comparing(it -> it.id.toString()))
            .limit(limit + 1L)
            .toList();
    var body = new LinkedHashMap<String, Object>();
    body.put("items", found.stream().limit(limit).map(FakeCommunityService::item).toList());
    body.put("next", found.size() > limit ? found.get(limit - 1).id.toString() : null);
    reply(exchange, 200, body);
  }

  private void activity(HttpExchange exchange) throws IOException {
    JsonNode request = json.readTree(exchange.getRequestBody().readAllBytes());
    try {
      Thread.sleep(activityDelayMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    if (failed(exchange, true)) {
      return;
    }
    String after = request.path("after").isNull() ? null : request.required("after").asString();
    int size = request.required("size").asInt();
    var found =
        tags.values().stream()
            .filter(it -> after == null || it.tag().compareTo(after) > 0)
            .sorted(Comparator.comparing(Tag::tag))
            .limit(size + 1L)
            .toList();
    var body = new LinkedHashMap<String, Object>();
    body.put("items", found.stream().limit(size).toList());
    body.put("next", found.size() > size ? found.get(size - 1).tag() : null);
    reply(exchange, 200, body);
  }

  private static Map<String, Object> item(Post post) {
    var item = new LinkedHashMap<String, Object>();
    item.put("id", post.id.toString());
    item.put("version", post.version);
    item.put("authorId", post.authorId.toString());
    item.put("createdAt", post.createdAt.toString());
    item.put("visibility", post.visibility);
    item.put("published", post.published);
    item.put("broken", post.broken);
    item.put("shared", post.shared);
    item.put("people", post.people);
    item.put("live", Map.of("text", post.text, "hashtags", post.hashtags));
    item.put(
        "draft",
        post.draftText == null ? null : Map.of("text", post.draftText, "hashtags", List.of()));
    return item;
  }

  private void reply(HttpExchange exchange, int status, Object body) throws IOException {
    byte[] bytes = json.writeValueAsBytes(body);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (var out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
