package vt.voyager.place_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.exception.GoogleRateLimitedException;
import vt.voyager.place_service.domain.exception.GoogleUnavailableException;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.SearchArea;

/** TC-011, phần adapter (place-coverage): Text Search IDs Only. */
class GooglePlacesTextSearchTest {
  static final Instant NOW = Instant.parse("2026-12-26T01:00:00Z");

  HttpServer server;
  final List<Map<String, String>> requests = new ArrayList<>();
  final AtomicInteger status = new AtomicInteger(200);
  final AtomicReference<String> body = new AtomicReference<>("{}");
  final AtomicReference<String> retryAfter = new AtomicReference<>();
  GooglePlacesTextSearch search;
  final JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          var h = exchange.getRequestHeaders();
          requests.add(
              Map.of(
                  "method", exchange.getRequestMethod(),
                  "path", exchange.getRequestURI().getRawPath(),
                  "key", String.valueOf(h.getFirst("X-Goog-Api-Key")),
                  "mask", String.valueOf(h.getFirst("X-Goog-FieldMask")),
                  "body", new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
          if (retryAfter.get() != null) exchange.getResponseHeaders().add("Retry-After", retryAfter.get());
          byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status.get(), bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
    search =
        new GooglePlacesTextSearch(
            URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"), "test-key", Duration.ofSeconds(5));
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void sendsAnIdsOnlyTextSearchInsideTheRectangle() {
    body.set("{\"places\":[{\"id\":\"ChIJ1\",\"displayName\":{\"text\":\"x\"}}]}");

    List<String> ids = search.searchIds("Cafe A", SearchArea.around(new Coordinates(16.0, 108.0)), 2);

    assertThat(ids).containsExactly("ChIJ1");
    var r = requests.getFirst();
    assertThat(r).containsEntry("method", "POST").containsEntry("path", "/v1/places:searchText")
        .containsEntry("key", "test-key").containsEntry("mask", "places.id");
    JsonNode sent = json.readTree(r.get("body"));
    assertThat(sent.path("textQuery").asString()).isEqualTo("Cafe A");
    assertThat(sent.path("pageSize").asInt()).isEqualTo(2);
    assertThat(sent.path("languageCode").asString()).isEqualTo("vi");
    JsonNode rect = sent.path("locationRestriction").path("rectangle");
    assertThat(rect.path("low").path("latitude").asDouble()).isCloseTo(15.9985, org.assertj.core.data.Offset.offset(1e-9));
    assertThat(rect.path("high").path("longitude").asDouble()).isCloseTo(108.00156, org.assertj.core.data.Offset.offset(1e-5));
  }

  @Test
  void emptyAnswersHaveNoIds_andInvalidIdsAreUnavailable() {
    body.set("{}");
    assertThat(search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2)).isEmpty();
    body.set("{\"places\":[]}");
    assertThat(search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2)).isEmpty();
    body.set("{\"places\":[{\"id\":\"bad id/\"}]}");
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOf(GoogleUnavailableException.class);
    body.set("not json");
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOf(GoogleUnavailableException.class);
  }

  @Test
  void rateLimitsAndErrors() {
    status.set(429);
    retryAfter.set("30");
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOfSatisfying(GoogleRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(30)));
    status.set(503);
    retryAfter.set(null);
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOfSatisfying(GoogleRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(60)));
    retryAfter.set("Sat, 26 Dec 2026 01:05:00 GMT");
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOfSatisfying(GoogleRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(300)));
    retryAfter.set("soon");
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOfSatisfying(GoogleRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(60)));
    assertThat(new GoogleRateLimitedException(429, null, NOW.minusSeconds(1)).retryAt(NOW)).isEqualTo(NOW);
    status.set(500);
    retryAfter.set(null);
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOf(GoogleUnavailableException.class).hasMessageContaining("500");
    server.stop(0);
    assertThatThrownBy(() -> search.searchIds("x", SearchArea.around(new Coordinates(16, 108)), 2))
        .isInstanceOf(GoogleUnavailableException.class);
  }
}
