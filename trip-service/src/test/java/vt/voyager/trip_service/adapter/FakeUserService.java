package vt.voyager.trip_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * API nội bộ của user-service: {@code /internal/social/users/{id}/circle} và {@code
 * /internal/users/summaries?ids=}. Ghi lại header {@code Authorization} của mỗi lời gọi.
 */
public class FakeUserService {
  public record Circle(Set<UUID> friends, Set<UUID> blocked) {}

  /** userId → vòng quan hệ; không có thì vòng rỗng. */
  public final Map<UUID, Circle> circles = new ConcurrentHashMap<>();
  /** userId → tên hiển thị; người không có tên vẫn được trả với {@code displayName} null. */
  public final Map<UUID, String> names = new ConcurrentHashMap<>();
  public final List<String> authorizations = new CopyOnWriteArrayList<>();
  /** Khác 0 thì {@code circle} trả mã này. */
  public volatile int circleStatus;
  /** Khác 0 thì {@code summaries} trả mã này. */
  public volatile int summariesStatus;
  private final HttpServer server;

  public FakeUserService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/internal/social/users/", this::circle);
    server.createContext("/internal/users/summaries", this::summaries);
    server.start();
  }

  public String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void reset() {
    circles.clear();
    names.clear();
    authorizations.clear();
    circleStatus = 0;
    summariesStatus = 0;
  }

  public void friends(UUID user, Set<UUID> friends, Set<UUID> blocked) {
    circles.put(user, new Circle(friends, blocked));
  }

  private void circle(HttpExchange exchange) throws IOException {
    authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
    if (circleStatus != 0) {
      FakePlaceService.reply(exchange, circleStatus, "{}");
      return;
    }
    String path = exchange.getRequestURI().getPath();
    var user = UUID.fromString(path.split("/")[4]);
    var circle = circles.getOrDefault(user, new Circle(Set.of(), Set.of()));
    FakePlaceService.reply(
        exchange,
        200,
        "{\"friendIds\":%s,\"followingIds\":[],\"blockedIds\":%s}"
            .formatted(ids(circle.friends()), ids(circle.blocked())));
  }

  private void summaries(HttpExchange exchange) throws IOException {
    authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
    if (summariesStatus != 0) {
      FakePlaceService.reply(exchange, summariesStatus, "{}");
      return;
    }
    String query = exchange.getRequestURI().getRawQuery();
    var body =
        java.util.Arrays.stream(query.split("&"))
            .filter(p -> p.startsWith("ids="))
            .flatMap(p -> java.util.Arrays.stream(p.substring(4).split("%2C|,")))
            .filter(s -> !s.isBlank())
            .map(UUID::fromString)
            .filter(id -> names.containsKey(id))
            .map(
                id ->
                    "{\"userId\":\"%s\",\"username\":\"u%s\",\"displayName\":\"%s\",\"avatar\":{\"url512\":\"https://cdn/a512.jpg\",\"url128\":\"https://cdn/a128.jpg\"}}"
                        .formatted(id, id.toString().substring(0, 4), names.get(id)))
            .collect(Collectors.joining(",", "[", "]"));
    FakePlaceService.reply(exchange, 200, body);
  }

  private static String ids(Set<UUID> ids) {
    return ids.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"));
  }
}
