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
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.exception.CommonsRateLimitedException;
import vt.voyager.place_service.domain.exception.CommonsUnavailableException;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;

/** TC-008, phần adapter (place-coverage): request theo lô, normalized/redirect, missing, lỗi HTTP. */
class MediaWikiCommonsClientTest {
  static final Instant NOW = Instant.parse("2026-12-26T01:00:00Z");
  static final String UA = "Voyager/1.0 (place-ingest)";

  HttpServer server;
  final List<Map<String, String>> requests = new ArrayList<>();
  final List<String> userAgents = new ArrayList<>();
  final AtomicReference<Integer> status = new AtomicReference<>(200);
  final AtomicReference<String> retryAfter = new AtomicReference<>();
  final AtomicReference<String> body = new AtomicReference<>("{}");
  MediaWikiCommonsClient client;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/w/api.php",
        exchange -> {
          userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
          Map<String, String> params = new HashMap<>();
          for (String part : exchange.getRequestURI().getRawQuery().split("&")) {
            int eq = part.indexOf('=');
            params.put(part.substring(0, eq), URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
          }
          requests.add(params);
          if (retryAfter.get() != null) {
            exchange.getResponseHeaders().add("Retry-After", retryAfter.get());
          }
          byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status.get(), bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
    client =
        new MediaWikiCommonsClient(
            URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/w/api.php"), UA, Duration.ofSeconds(5));
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  static CommonsFileName name(String raw) {
    return CommonsFileName.parse(raw).orElseThrow();
  }

  static String page(String title, String license, String artist) {
    String slug = title.replace(' ', '_');
    return """
        {"pageid":1,"ns":6,"title":"File:%s","imagerepository":"local","imageinfo":[{
          "size":1000,"width":4000,"height":3000,
          "thumburl":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/%s/500px-%s","thumbwidth":500,
          "url":"https://upload.wikimedia.org/wikipedia/commons/a/ab/%s",
          "descriptionurl":"https://commons.wikimedia.org/wiki/File:%s",
          "mime":"image/jpeg",
          "extmetadata":{"License":{"value":"%s","source":"commons-desc-page"},
                         "Artist":{"value":"%s","source":"commons-desc-page"},
                         "NonFree":{"value":"false"}}}]}"""
        .formatted(title, slug, slug, slug, slug, license, artist);
  }

  @Test
  void sendsOneBatchedRequestAndReadsMetadata() {
    body.set(
        "{\"batchcomplete\":true,\"query\":{\"pages\":["
            + page("A.jpg", "cc-by-4.0", "<a href=\\\"x\\\">Ann</a>")
            + ","
            + page("B.jpg", "cc0", "Bob")
            + ","
            + page("C.jpg", "cc-by-sa-4.0", "Cy")
            + "]}}");
    var files = new LinkedHashSet<>(List.of(name("A.jpg"), name("B.jpg"), name("C.jpg")));

    Map<CommonsFileName, CommonsFile> found = client.fetch(files);

    assertThat(requests).hasSize(1);
    Map<String, String> params = requests.getFirst();
    assertThat(params.get("titles")).isEqualTo("File:A.jpg|File:B.jpg|File:C.jpg");
    assertThat(params)
        .containsEntry("action", "query")
        .containsEntry("prop", "imageinfo")
        .containsEntry("iiprop", "url|extmetadata|mime|size")
        .containsEntry("iiurlwidth", "500")
        .containsEntry("formatversion", "2")
        .containsEntry("format", "json");
    assertThat(userAgents).containsExactly(UA);
    CommonsFile a = found.get(name("A.jpg"));
    assertThat(a.license()).isEqualTo("cc-by-4.0");
    assertThat(a.artistHtml()).isEqualTo("<a href=\"x\">Ann</a>");
    assertThat(a.width()).isEqualTo(4000);
    assertThat(a.mime()).isEqualTo("image/jpeg");
    assertThat(a.nonFree()).isFalse();
    assertThat(a.descriptionUrl()).isEqualTo("https://commons.wikimedia.org/wiki/File:A.jpg");
    assertThat(a.thumbUrl()).endsWith("/500px-A.jpg");
    assertThat(a.url()).isEqualTo("https://upload.wikimedia.org/wikipedia/commons/a/ab/A.jpg");
    assertThat(found).hasSize(3);
  }

  @Test
  void followsNormalizationAndRedirectsAndSkipsMissingPages() {
    body.set(
        """
        {"query":{
          "normalized":[{"fromencoded":false,"from":"File:lower.jpg","to":"File:Lower.jpg"}],
          "redirects":[{"from":"File:Old.jpg","to":"File:New.jpg"}],
          "pages":[%s,%s,{"ns":6,"title":"File:Gone.jpg","missing":true}]}}"""
            .formatted(page("Lower.jpg", "cc0", "L"), page("New.jpg", "cc0", "N")));

    var found = client.fetch(new LinkedHashSet<>(List.of(name("lower.jpg"), name("Old.jpg"), name("Gone.jpg"))));

    assertThat(found).containsOnlyKeys(name("lower.jpg"), name("Old.jpg"));
    assertThat(found.get(name("Old.jpg")).fileTitle()).isEqualTo("New.jpg");
  }

  @Test
  void readsNonFreeAndToleratesMissingMetadata() {
    body.set(
        """
        {"query":{"pages":[{"ns":6,"title":"File:X.jpg","imageinfo":[{"width":10,"url":"u","descriptionurl":"d",
          "mime":"image/png","extmetadata":{"NonFree":{"value":"true"}}}]},
          {"ns":6,"title":"File:Y.jpg"}]}}""");

    var found = client.fetch(new LinkedHashSet<>(List.of(name("X.jpg"), name("Y.jpg"))));

    CommonsFile x = found.get(name("X.jpg"));
    assertThat(x.nonFree()).isTrue();
    assertThat(x.license()).isNull();
    assertThat(x.artistHtml()).isNull();
    assertThat(x.thumbUrl()).isNull();
    assertThat(found).doesNotContainKey(name("Y.jpg"));
  }

  /** TC-018, phần adapter: một request categorymembers, file mới trước, tối đa {@code limit}. */
  @Test
  void listsTheFilesOfACategory() {
    body.set(
        """
        {"query":{"pages":[{"ns":14,"title":"Category:Hai Van Pass"}],
          "categorymembers":[{"ns":6,"title":"File:A b.jpg"},{"ns":6,"title":"File:Doc.pdf"},{"ns":6,"title":"File:C.png"}]}}""");

    var files = client.categoryFiles(CommonsCategoryName.parse("Hai Van Pass").orElseThrow(), 50);

    assertThat(files).hasValueSatisfying(list -> assertThat(list).extracting(CommonsFileName::title).containsExactly("A b.jpg", "C.png"));
    Map<String, String> params = requests.getFirst();
    assertThat(params)
        .containsEntry("list", "categorymembers")
        .containsEntry("cmtitle", "Category:Hai Van Pass")
        .containsEntry("cmtype", "file")
        .containsEntry("cmlimit", "50")
        .containsEntry("cmsort", "timestamp")
        .containsEntry("cmdir", "desc")
        .doesNotContainKey("prop");
  }

  @Test
  void aMissingCategoryWithoutMembersIsEmpty_butMembersWinOverAMissingPage() {
    body.set("{\"query\":{\"pages\":[{\"ns\":14,\"title\":\"Category:X\",\"missing\":true}],\"categorymembers\":[]}}");
    assertThat(client.categoryFiles(CommonsCategoryName.parse("X").orElseThrow(), 50)).isEmpty();

    body.set(
        "{\"query\":{\"pages\":[{\"ns\":14,\"title\":\"Category:X\",\"missing\":true}],"
            + "\"categorymembers\":[{\"ns\":6,\"title\":\"File:A.jpg\"}]}}");
    assertThat(client.categoryFiles(CommonsCategoryName.parse("X").orElseThrow(), 50)).hasValueSatisfying(l -> assertThat(l).hasSize(1));

    body.set("{\"query\":{\"pages\":[{\"ns\":14,\"title\":\"Category:X\"}]}}");
    assertThat(client.categoryFiles(CommonsCategoryName.parse("X").orElseThrow(), 50)).hasValueSatisfying(l -> assertThat(l).isEmpty());

    status.set(429);
    retryAfter.set("30");
    assertThatThrownBy(() -> client.categoryFiles(CommonsCategoryName.parse("X").orElseThrow(), 50))
        .isInstanceOf(CommonsRateLimitedException.class);
    status.set(500);
    retryAfter.set(null);
    assertThatThrownBy(() -> client.categoryFiles(CommonsCategoryName.parse("X").orElseThrow(), 50))
        .isInstanceOf(CommonsUnavailableException.class);
    status.set(200);
    body.set("{\"error\":{\"code\":\"x\"}}");
    assertThatThrownBy(() -> client.categoryFiles(CommonsCategoryName.parse("X").orElseThrow(), 50))
        .isInstanceOf(CommonsUnavailableException.class);
  }

  @Test
  void emptyRequestSendsNothing() {
    assertThat(client.fetch(new LinkedHashSet<>())).isEmpty();
    assertThat(requests).isEmpty();
  }

  @Test
  void rateLimitsCarryRetryAfter() {
    status.set(429);
    retryAfter.set("120");
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOfSatisfying(
            CommonsRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(120)));

    status.set(503);
    retryAfter.set(null);
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOfSatisfying(
            CommonsRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(60)));

    status.set(429);
    Instant at = NOW.plusSeconds(300);
    retryAfter.set(DateTimeFormatter.RFC_1123_DATE_TIME.format(at.atOffset(ZoneOffset.UTC)));
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOfSatisfying(CommonsRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(at));

    retryAfter.set("soon");
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOfSatisfying(
            CommonsRateLimitedException.class, e -> assertThat(e.retryAt(NOW)).isEqualTo(NOW.plusSeconds(60)));
    assertThat(new CommonsRateLimitedException(429, null, NOW.minusSeconds(5)).retryAt(NOW)).isEqualTo(NOW);
  }

  @Test
  void otherFailuresAreUnavailable() {
    status.set(500);
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOf(CommonsUnavailableException.class)
        .hasMessageContaining("500");

    status.set(200);
    body.set("not json");
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOf(CommonsUnavailableException.class);

    body.set("{\"error\":{\"code\":\"toomanyvalues\"}}");
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOf(CommonsUnavailableException.class)
        .hasMessageContaining("toomanyvalues");

    server.stop(0);
    assertThatThrownBy(() -> client.fetch(new LinkedHashSet<>(List.of(name("A.jpg")))))
        .isInstanceOf(CommonsUnavailableException.class);
  }
}
