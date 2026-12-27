package vt.voyager.trip_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * API công khai của place-service: {@code /api/places/regions} và {@code /api/places/{id}}. Server
 * HTTP của JDK trên 127.0.0.1, không gọi mạng thật (NFR-006).
 */
public class FakePlaceService {
  /** Mã → tên. Có 25 tỉnh giả {@code P01…P25} để thử giới hạn 20 điểm đến. */
  public static final Map<String, String> PROVINCES = provinces();

  public final AtomicInteger regionCalls = new AtomicInteger();
  public final AtomicInteger placeCalls = new AtomicInteger();
  /** Khác 0 thì {@code /regions} trả mã này. */
  public volatile int regionStatus;
  /** Khác 0 thì {@code /api/places/{id}} trả mã này cho mọi id. */
  public volatile int placeStatus;
  public volatile long placeDelayMillis;
  /** id → JSON của PlaceDetailResponse. Không có thì 404. */
  public final Map<String, String> places = new ConcurrentHashMap<>();
  private final HttpServer server;

  public FakePlaceService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/api/places/regions", this::regions);
    server.createContext("/api/places/", this::place);
    server.start();
  }

  public String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void reset() {
    regionStatus = 0;
    placeStatus = 0;
    placeDelayMillis = 0;
    places.clear();
    regionCalls.set(0);
    placeCalls.set(0);
  }

  private static Map<String, String> provinces() {
    var map = new java.util.LinkedHashMap<String, String>();
    map.put("TUYEN_QUANG", "Tuyên Quang");
    map.put("DA_NANG", "Đà Nẵng");
    map.put("HA_NOI", "Hà Nội");
    for (int i = 1; i <= 25; i++) {
      map.put("P%02d".formatted(i), "Tỉnh %02d".formatted(i));
    }
    return Map.copyOf(map);
  }

  private void regions(HttpExchange exchange) throws IOException {
    regionCalls.incrementAndGet();
    if (regionStatus != 0) {
      reply(exchange, regionStatus, "{}");
      return;
    }
    var provinces = new StringBuilder();
    PROVINCES.forEach(
        (code, name) ->
            provinces
                .append(provinces.isEmpty() ? "" : ",")
                .append("{\"code\":\"%s\",\"name\":\"%s\"}".formatted(code, name)));
    String body =
        "{\"provinces\":[" + provinces + "],\"destinations\":["
            + "{\"code\":\"HOI_AN\",\"name\":\"Hội An\",\"provinceCode\":\"DA_NANG\"},"
            + "{\"code\":\"BA_NA\",\"name\":\"Bà Nà\",\"provinceCode\":\"DA_NANG\"}]}";
    reply(exchange, 200, body);
  }

  /**
   * Đăng ký một Place dạng {@code PlaceDetailResponse} của place-service: toạ độ, thời lượng gợi ý
   * (có thể null), mở cửa 07:00–17:00 mọi ngày, một ảnh CC.
   */
  public UUID addPlace(String name, Integer durationMinutes, double latitude, double longitude) {
    var id = UUID.randomUUID();
    var days = new StringBuilder();
    for (int d = 1; d <= 7; d++) {
      days.append(d == 1 ? "" : ",")
          .append("{\"dayOfWeek\":")
          .append(d)
          .append(",\"periods\":[{\"opens\":\"07:00\",\"closes\":\"17:00\",\"allDay\":false}]}");
    }
    places.put(
        id.toString(),
        """
        {"id":"%s","name":"%s","categories":["CULTURE"],"latitude":%s,"longitude":%s,
         "openingHours":{"known":true,"days":[%s]},
         "suggestedDurationMinutes":%s,
         "photos":[{"thumbnailUrl":"https://cdn/t.jpg","displayUrl":"https://cdn/d.jpg",
           "author":"A","license":"CC BY 4.0","licenseUrl":null,
           "sourceUrl":"https://commons/x","source":"WIKIMEDIA_COMMONS"}]}"""
            .formatted(id, name, latitude, longitude, days, durationMinutes));
    return id;
  }

  private void place(HttpExchange exchange) throws IOException {
    placeCalls.incrementAndGet();
    if (placeDelayMillis > 0) {
      try {
        Thread.sleep(placeDelayMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    if (placeStatus != 0) {
      reply(exchange, placeStatus, "{}");
      return;
    }
    String id = exchange.getRequestURI().getPath().substring("/api/places/".length());
    String body = places.get(id);
    if (body == null) {
      reply(exchange, 404, "{\"status\":404,\"code\":\"PLACE_NOT_FOUND\"}");
    } else {
      reply(exchange, 200, body);
    }
  }

  static void reply(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    try {
      exchange.sendResponseHeaders(status, bytes.length);
      exchange.getResponseBody().write(bytes);
    } catch (IOException e) {
      // Bên gọi đã bỏ (timeout): không có gì để làm.
    } finally {
      exchange.close();
    }
  }
}
