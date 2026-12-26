package vt.voyager.recommend_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API nội bộ về bản sao người của user-service. */
class FakeUserService {
  record Person(UUID id, String name, String username, boolean locked) {}

  final Map<UUID, Person> people = new ConcurrentHashMap<>();
  final AtomicInteger lookups = new AtomicInteger();
  final AtomicInteger largestLookup = new AtomicInteger();
  final AtomicInteger pages = new AtomicInteger();
  volatile boolean down;
  /** Mỗi trang đọc toàn bộ trả lời chậm chừng này, sau khi đã chụp dữ liệu. */
  volatile long pageDelayMillis;

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpServer server;

  FakeUserService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/internal/users/copies", this::copies);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void reset() {
    down = false;
    pageDelayMillis = 0;
    people.clear();
    lookups.set(0);
    largestLookup.set(0);
    pages.set(0);
  }

  Person put(UUID id, String name, String username, boolean locked) {
    var person = new Person(id, name, username, locked);
    people.put(id, person);
    return person;
  }

  private void copies(HttpExchange exchange) throws IOException {
    var body = new LinkedHashMap<String, Object>();
    if (exchange.getRequestMethod().equals("POST")) {
      JsonNode ids = json.readTree(exchange.getRequestBody().readAllBytes()).required("ids");
      lookups.incrementAndGet();
      largestLookup.accumulateAndGet(ids.size(), Math::max);
      var found = new ArrayList<Person>();
      for (JsonNode it : ids) {
        var person = people.get(UUID.fromString(it.asString()));
        if (person != null) {
          found.add(person);
        }
      }
      body.put("items", found);
    } else {
      pages.incrementAndGet();
      var query = new HashMap<String, String>();
      for (String pair : exchange.getRequestURI().getRawQuery().split("&")) {
        var parts = pair.split("=", 2);
        query.put(parts[0], parts[1]);
      }
      String after = query.get("after");
      int limit = Integer.parseInt(query.get("limit"));
      var found =
          people.values().stream()
              .filter(it -> after == null || it.id().toString().compareTo(after) > 0)
              .sorted(Comparator.comparing(it -> it.id().toString()))
              .limit(limit + 1L)
              .toList();
      body.put("items", found.stream().limit(limit).toList());
      body.put("next", found.size() > limit ? found.get(limit - 1).id() : null);
      try {
        Thread.sleep(pageDelayMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    byte[] bytes = json.writeValueAsBytes(body);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(down ? 503 : 200, bytes.length);
    try (var out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
