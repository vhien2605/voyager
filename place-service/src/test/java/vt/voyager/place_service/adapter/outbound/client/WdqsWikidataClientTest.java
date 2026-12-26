package vt.voyager.place_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.exception.WikidataRateLimitedException;
import vt.voyager.place_service.domain.exception.WikidataUnavailableException;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.WikidataEntity;

/** TC-025, phần adapter: User-Agent, truy vấn theo lô, 429/503 và Retry-After, lỗi khác. */
class WdqsWikidataClientTest {
  static final Instant NOW = Instant.parse("2026-12-26T01:00:00Z");
  static final String UA = "Voyager/1.0 (place-ingest; +ops@example.org)";

  HttpServer server;
  final List<String> userAgents = new ArrayList<>();
  final List<String> queries = new ArrayList<>();
  final AtomicReference<Response> next = new AtomicReference<>();
  WdqsWikidataClient client;

  record Response(int status, String body, Map<String, String> headers, long delayMs) {
    static Response ok(String body) {
      return new Response(200, body, Map.of("Content-Type", "application/sparql-results+json"), 0);
    }
  }

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/sparql",
        exchange -> {
          userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
          String raw = exchange.getRequestURI().getRawQuery();
          for (String part : raw.split("&")) {
            if (part.startsWith("query=")) {
              queries.add(URLDecoder.decode(part.substring(6), StandardCharsets.UTF_8));
            }
          }
          Response r = next.get();
          try {
            Thread.sleep(r.delayMs());
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          r.headers().forEach((k, v) -> exchange.getResponseHeaders().add(k, v));
          byte[] body = r.body().getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(r.status(), body.length == 0 ? -1 : body.length);
          if (body.length > 0) {
            exchange.getResponseBody().write(body);
          }
          exchange.close();
        });
    server.start();
    client = client(Duration.ofSeconds(5));
  }

  WdqsWikidataClient client(Duration timeout) {
    URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/sparql");
    return new WdqsWikidataClient(endpoint, UA, timeout);
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void asksForTheWholeBatchInOneQueryWithTheVoyagerUserAgent() {
    next.set(
        Response.ok(
            """
            {"head":{"vars":["item","labelVi","descVi"]},"results":{"bindings":[
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q10"},
               "labelVi":{"type":"literal","xml:lang":"vi","value":"Cầu Rồng"},
               "descVi":{"type":"literal","xml:lang":"vi","value":"cầu ở Đà Nẵng"}},
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q11"},
               "labelVi":{"type":"literal","xml:lang":"vi","value":"Quán Lớn"}}
            ]}}
            """));

    Map<String, WikidataEntity> found = client.fetch(new LinkedHashSet<>(List.of("Q10", "Q11", "Q12")));

    assertThat(found)
        .containsOnly(
            Map.entry("Q10", new WikidataEntity("Cầu Rồng", "cầu ở Đà Nẵng")),
            Map.entry("Q11", new WikidataEntity("Quán Lớn", null)));
    assertThat(userAgents).containsExactly(UA);
    assertThat(UA).startsWith("Voyager/");
    assertThat(queries).hasSize(1);
    assertThat(queries.getFirst()).contains("wd:Q10 wd:Q11 wd:Q12").contains("\"vi\"");
  }

  /** TC-007 kết quả 4 và 5 (place-coverage): truy vấn có P18; mọi giá trị P18 được giữ. */
  @Test
  void readsEveryP18ImageOfAnItem() {
    next.set(
        Response.ok(
            """
            {"results":{"bindings":[
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q10"},
               "labelVi":{"type":"literal","value":"Cầu Rồng"},
               "image":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/A.jpg"}},
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q10"},
               "labelVi":{"type":"literal","value":"Cầu Rồng"},
               "image":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/B%20c.jpg"}},
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q10"},
               "image":{"type":"uri","value":"http://example.com/x.jpg"}},
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q11"},
               "image":{"type":"uri","value":"http://commons.wikimedia.org/wiki/Special:FilePath/Only.png"}}
            ]}}
            """));

    Map<String, WikidataEntity> found = client.fetch(new LinkedHashSet<>(List.of("Q10", "Q11")));

    assertThat(queries.getFirst()).contains("wdt:P18");
    assertThat(found.get("Q10").labelVi()).isEqualTo("Cầu Rồng");
    assertThat(found.get("Q10").imageFiles()).extracting(CommonsFileName::title).containsExactly("A.jpg", "B c.jpg");
    assertThat(found.get("Q11").labelVi()).isNull();
    assertThat(found.get("Q11").imageFiles()).extracting(CommonsFileName::title).containsExactly("Only.png");
  }

  /** TC-018 và TC-007 kết quả 4 (place-coverage): P373 là category Commons của mục. */
  @Test
  void readsTheCommonsCategory() {
    next.set(
        Response.ok(
            """
            {"results":{"bindings":[
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q10"},
               "cat":{"type":"literal","value":"Hai Van Pass"}},
              {"item":{"type":"uri","value":"http://www.wikidata.org/entity/Q11"},
               "cat":{"type":"literal","value":"bad|name"}}
            ]}}
            """));

    Map<String, WikidataEntity> found = client.fetch(new LinkedHashSet<>(List.of("Q10", "Q11")));

    assertThat(queries.getFirst()).contains("wdt:P18").contains("wdt:P373");
    assertThat(found.get("Q10").commonsCategory().title()).isEqualTo("Hai Van Pass");
    assertThat(found).doesNotContainKey("Q11");
  }

  @Test
  void neverPutsSomethingThatIsNotAQidIntoTheQuery() {
    next.set(Response.ok("{\"results\":{\"bindings\":[]}}"));

    client.fetch(Set.of("Q10", "Q1} . ?x ?y ?z . {", "q7"));

    assertThat(queries.getFirst()).contains("wd:Q10").doesNotContain("?z").doesNotContain("q7");
  }

  @Test
  void anEmptyOrInvalidBatchDoesNotCallTheService() {
    assertThat(client.fetch(Set.of("bad"))).isEmpty();
    assertThat(queries).isEmpty();
  }

  @Test
  void tc025a_429WithSecondsGivesThatDelay() {
    next.set(new Response(429, "", Map.of("Retry-After", "120"), 0));

    assertThatThrownBy(() -> client.fetch(Set.of("Q10")))
        .isInstanceOfSatisfying(
            WikidataRateLimitedException.class,
            e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(120)));
  }

  @Test
  void tc025b_429WithAnHttpDateGivesThatInstant() {
    next.set(new Response(429, "", Map.of("Retry-After", "Sat, 26 Dec 2026 01:05:00 GMT"), 0));

    assertThatThrownBy(() -> client.fetch(Set.of("Q10")))
        .isInstanceOfSatisfying(
            WikidataRateLimitedException.class,
            e -> assertThat(e.retryAt(NOW)).isEqualTo(Instant.parse("2026-12-26T01:05:00Z")));
  }

  @Test
  void tc025c_429WithoutOrWithAnUnreadableHeaderWaitsSixtySeconds() {
    next.set(new Response(429, "", Map.of(), 0));
    assertThatThrownBy(() -> client.fetch(Set.of("Q10")))
        .isInstanceOfSatisfying(
            WikidataRateLimitedException.class,
            e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(60)));

    next.set(new Response(503, "", Map.of("Retry-After", "soon"), 0));
    assertThatThrownBy(() -> client.fetch(Set.of("Q10")))
        .isInstanceOfSatisfying(
            WikidataRateLimitedException.class,
            e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(60)));
  }

  @Test
  void tc025d_otherStatusesAndBrokenBodiesAreUnavailable() {
    next.set(new Response(500, "oops", Map.of(), 0));
    assertThatThrownBy(() -> client.fetch(Set.of("Q10")))
        .isInstanceOf(WikidataUnavailableException.class)
        .hasMessageContaining("500");

    next.set(Response.ok("not json"));
    assertThatThrownBy(() -> client.fetch(Set.of("Q10"))).isInstanceOf(WikidataUnavailableException.class);
  }

  @Test
  void aTimeoutIsUnavailable() {
    next.set(new Response(200, "{}", Map.of(), 1_500));

    assertThatThrownBy(() -> client(Duration.ofMillis(300)).fetch(Set.of("Q10")))
        .isInstanceOf(WikidataUnavailableException.class);
  }

  @Test
  void aRefusedConnectionIsUnavailable() {
    server.stop(0);

    assertThatThrownBy(() -> client.fetch(Set.of("Q10"))).isInstanceOf(WikidataUnavailableException.class);
  }
}
