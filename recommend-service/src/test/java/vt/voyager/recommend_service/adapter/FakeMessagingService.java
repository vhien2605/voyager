package vt.voyager.recommend_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API nội bộ của messaging-service và điểm cấp token của Keycloak, cùng một cổng. */
class FakeMessagingService {
  record Key(UUID conversationId, long seq) {
    String id() {
      return conversationId + ":" + seq;
    }
  }

  /** {@code text} null: đã thu hồi hoặc dòng hệ thống. */
  record Source(Key key, Instant sentAt, String text, Instant changedAt) {}

  final Map<Key, Source> messages = new ConcurrentHashMap<>();
  final Map<UUID, Instant> removed = new ConcurrentHashMap<>();
  final List<String> authorizations = Collections.synchronizedList(new ArrayList<>());
  /** {@code since} của từng lời gọi changes. */
  final List<Instant> changesSince = Collections.synchronizedList(new ArrayList<>());

  final AtomicInteger lookups = new AtomicInteger();
  final AtomicInteger largestLookup = new AtomicInteger();
  volatile boolean down;
  volatile long delayMillis;
  /** Khác 0: từ trang changes thứ này trở đi trả 500. */
  volatile int failFromPage;

  volatile Runnable beforeChangesReply = () -> {};
  private final AtomicInteger pages = new AtomicInteger();
  /** Số token đã cấp cho recommend-service. */
  final AtomicInteger tokens = new AtomicInteger();

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpServer server;

  FakeMessagingService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/realms/voyager/protocol/openid-connect/token", this::token);
    server.createContext("/internal/messages/lookup", this::lookup);
    server.createContext("/internal/messages/changes", this::changes);
    server.createContext("/internal/conversations/removed", this::removedSince);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void reset() {
    recover();
    messages.clear();
    removed.clear();
    authorizations.clear();
    changesSince.clear();
  }

  void recover() {
    down = false;
    delayMillis = 0;
    failFromPage = 0;
    pages.set(0);
    beforeChangesReply = () -> {};
  }

  Key send(UUID conversation, long seq, String text) {
    return send(conversation, seq, text, now());
  }

  Key send(UUID conversation, long seq, String text, Instant sentAt) {
    var key = new Key(conversation, seq);
    messages.put(key, new Source(key, sentAt, text, now()));
    return key;
  }

  void recall(Key key) {
    var old = messages.get(key);
    messages.put(key, new Source(key, old.sentAt(), null, now()));
  }

  void removeConversation(UUID conversation) {
    messages.keySet().removeIf(it -> it.conversationId().equals(conversation));
    removed.put(conversation, now());
  }

  private static Instant now() {
    return Instant.now().truncatedTo(ChronoUnit.MILLIS);
  }

  private void token(HttpExchange exchange) throws IOException {
    tokens.incrementAndGet();
    reply(
        exchange,
        200,
        Map.of("access_token", "service-token", "token_type", "Bearer", "expires_in", 300));
  }

  private boolean refused(HttpExchange exchange) throws IOException {
    authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
    try {
      Thread.sleep(delayMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    if (down) {
      reply(exchange, 503, Map.of());
    }
    return down;
  }

  private void lookup(HttpExchange exchange) throws IOException {
    JsonNode ids = json.readTree(exchange.getRequestBody().readAllBytes()).required("ids");
    lookups.incrementAndGet();
    largestLookup.accumulateAndGet(ids.size(), Math::max);
    if (refused(exchange)) {
      return;
    }
    var items = new ArrayList<Map<String, Object>>();
    for (JsonNode id : ids) {
      var found =
          messages.get(
              new Key(
                  UUID.fromString(id.required("conversationId").asString()),
                  id.required("seq").asLong()));
      if (found != null) {
        items.add(item(found));
      }
    }
    reply(exchange, 200, Map.of("items", items));
  }

  private void changes(HttpExchange exchange) throws IOException {
    var query = query(exchange);
    var since = Instant.parse(query.get("since"));
    String afterId = query.get("afterId");
    int size = Integer.parseInt(query.get("size"));
    changesSince.add(since);
    if (refused(exchange)) {
      return;
    }
    if (failFromPage > 0 && pages.incrementAndGet() >= failFromPage) {
      reply(exchange, 500, Map.of());
      return;
    }
    var found =
        messages.values().stream()
            .filter(
                it ->
                    it.changedAt().isAfter(since)
                        || it.changedAt().equals(since)
                            && (afterId == null || it.key().id().compareTo(afterId) > 0))
            .sorted(Comparator.comparing(Source::changedAt).thenComparing(it -> it.key().id()))
            .limit(size + 1L)
            .toList();
    var page = found.stream().limit(size).toList();
    var body = new LinkedHashMap<String, Object>();
    body.put("items", page.stream().map(FakeMessagingService::item).toList());
    body.put(
        "next",
        found.size() > size
            ? Map.of(
                "since", page.getLast().changedAt().toString(), "afterId", page.getLast().key().id())
            : null);
    beforeChangesReply.run();
    reply(exchange, 200, body);
  }

  private void removedSince(HttpExchange exchange) throws IOException {
    var since = Instant.parse(query(exchange).get("since"));
    if (refused(exchange)) {
      return;
    }
    reply(
        exchange,
        200,
        Map.of(
            "conversationIds",
            removed.entrySet().stream()
                .filter(it -> !it.getValue().isBefore(since))
                .map(it -> it.getKey().toString())
                .toList()));
  }

  private static Map<String, Object> item(Source it) {
    var item = new HashMap<String, Object>();
    item.put("conversationId", it.key().conversationId().toString());
    item.put("seq", it.key().seq());
    item.put("sentAt", it.sentAt().toString());
    item.put("text", it.text());
    return item;
  }

  private static Map<String, String> query(HttpExchange exchange) {
    var query = new HashMap<String, String>();
    for (String pair : exchange.getRequestURI().getRawQuery().split("&")) {
      var parts = pair.split("=", 2);
      query.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
    }
    return query;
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
