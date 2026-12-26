package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.adapter.outbound.client.WdqsWikidataClient;
import vt.voyager.place_service.application.usecase.WikidataEnrichmentUseCase;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PlaceWriteRepository;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceField;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * Wikidata Enrichment trên DB thật và WDQS giả (TC-024, TC-025): worker xếp hàng, use case ghi
 * qua repository JDBC, lỗi WDQS không làm hỏng API công khai.
 */
class WikidataEnrichmentIntegrationTest extends IngestTestSupport {
  static final PlaceId CAU_RONG_OSM = new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000c1"));

  @Autowired WikidataEnrichmentRepository queue;
  @Autowired PlaceWriteRepository places;
  @Autowired TransactionRunner tx;
  @Autowired org.flywaydb.core.Flyway flyway;
  @Autowired PhotoCandidateRepository photos;
  @Autowired vt.voyager.place_service.domain.repository.PhotoCategoryRepository categories;

  HttpServer wdqs;
  final AtomicReference<String> body = new AtomicReference<>("{\"results\":{\"bindings\":[]}}");
  final AtomicInteger status = new AtomicInteger(200);
  final List<String> userAgents = new ArrayList<>();
  final List<String> queries = new ArrayList<>();
  final MovableClock clock = new MovableClock(Instant.parse("2026-12-26T01:00:00Z"));
  WikidataEnrichmentUseCase useCase;

  @BeforeEach
  void fakeWdqs() throws IOException {
    wdqs = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    wdqs.createContext(
        "/sparql",
        exchange -> {
          userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
          queries.add(java.net.URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8));
          byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
          if (status.get() == 429) {
            exchange.getResponseHeaders().add("Retry-After", "120");
          }
          exchange.sendResponseHeaders(status.get(), bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    wdqs.start();
    var client =
        new WdqsWikidataClient(
            URI.create("http://127.0.0.1:" + wdqs.getAddress().getPort() + "/sparql"),
            "Voyager/1.0 (place-ingest)",
            Duration.ofSeconds(5));
    useCase = new WikidataEnrichmentUseCase(queue, photos, categories, client, tx, clock);
  }

  @AfterEach
  void stopWdqs() {
    wdqs.stop(0);
  }

  private Map<String, Object> row(String placeId) {
    return jdbc.queryForMap(
        "select qid, status, attempts, next_attempt_at, last_error from wikidata_enrichment"
            + " where place_id = ?::uuid",
        placeId);
  }

  private String source(PlaceId id, String field) {
    return jdbc.query(
        "select source from place_field_sources where place_id = ? and field = ?",
        rs -> rs.next() ? rs.getString(1) : null,
        id.value(),
        field);
  }

  /** Place nạp từ OSM, tên không dấu, chưa có mô tả, có mã Q (như Place A của TC-024). */
  private void ingestedPlaceWithoutAccents() {
    tx.run(
        () -> {
          places.insertPlace(CAU_RONG_OSM, "Cau Rong", "DA_NANG", null, LocalDate.of(2026, 12, 26));
          places.replaceCategories(CAU_RONG_OSM, Set.of(PlaceCategory.ATTRACTION));
          places.setSources(CAU_RONG_OSM, Set.of(PlaceField.NAME), DataSource.OSM);
          places.addReference(CAU_RONG_OSM, "OSM", "node/1");
          places.addReference(CAU_RONG_OSM, "WIKIDATA", "Q10");
        });
    queue.enqueueIfNeeded(CAU_RONG_OSM, clock.instant());
  }

  /**
   * place-coverage FR-004, FR-011 (phase Test 2026-12-26): mọi Place của run có mã Q vào hàng
   * Enrichment, kể cả seed đã đủ tên có dấu và mô tả (như Cầu Rồng), để P18 và P373 được đọc. Phần
   * text vẫn theo RULE-01 của place-ingest (tc024). Trước đây chỉ Place thiếu mô tả hoặc tên không
   * dấu mới vào hàng, nên ảnh của các điểm seed không bao giờ được lấy.
   */
  @Test
  void theWorkerQueuesEveryIngestedPlaceWithAQid_soItsPhotosAreRead() {
    UUID run = ingestDaNang();

    assertThat(row(seed("0106"))).containsEntry("qid", "Q5305270").containsEntry("status", "PENDING");
    Integer withQid =
        jdbc.queryForObject(
            "select count(distinct c.place_id) from ingest_candidates c"
                + " join place_provider_refs w on w.place_id = c.place_id and w.provider = 'WIKIDATA'"
                + " where c.run_id = ? and c.outcome in ('CREATED', 'MERGED')",
            Integer.class,
            run);
    Integer rows = jdbc.queryForObject("select count(*) from wikidata_enrichment", Integer.class);
    assertThat(rows).isEqualTo(withQid).isGreaterThan(0);
    // counters.enriched: số Place của run có trong hàng Wikidata Enrichment.
    assertThat(get("/internal/ingest-runs/" + run, TOKEN).body()).contains("\"enriched\":" + withQid);
  }

  /** V14 đưa một lần mọi Place có mã Q mà chưa có dòng Enrichment vào hàng. */
  @Test
  void v14QueuesPlacesWithAQidThatWereLeftOut() {
    flyway.clean();
    org.flywaydb.core.Flyway.configure().configuration(flyway.getConfiguration()).target("13").load().migrate();
    // Seed Cầu Rồng (0106) có tên có dấu, có mô tả và mã Q, nên luật cũ chưa bao giờ đưa vào hàng.
    assertThat(jdbc.queryForObject("select count(*) from wikidata_enrichment", Integer.class)).isZero();

    flyway.migrate();

    assertThat(row(seed("0106"))).containsEntry("qid", "Q5305270").containsEntry("status", "PENDING");
  }

  @Test
  void tc024_fillsTheDescriptionAndAccentedName_seedStaysAsItIs() {
    ingestedPlaceWithoutAccents();
    jdbc.update(
        "insert into wikidata_enrichment (place_id, qid, next_attempt_at) values (?::uuid, 'Q1091054', ?)",
        seed("0002"),
        java.sql.Timestamp.from(clock.instant()));
    String seedDescription =
        jdbc.queryForObject("select description from places where id = ?::uuid", String.class, seed("0002"));
    body.set(
        """
        {"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q10"},
           "labelVi":{"value":"Cầu Rồng"},"descVi":{"value":"cầu ở Đà Nẵng"}},
          {"item":{"value":"http://www.wikidata.org/entity/Q1091054"},
           "labelVi":{"value":"Chùa Cầu Nhật Bản"},"descVi":{"value":"x"}}
        ]}}
        """);

    assertThat(useCase.runOnce()).isTrue();

    var place = jdbc.queryForMap("select name, description from places where id = ?", CAU_RONG_OSM.value());
    assertThat(place).containsEntry("name", "Cầu Rồng").containsEntry("description", "cầu ở Đà Nẵng");
    assertThat(source(CAU_RONG_OSM, "NAME")).isEqualTo("WIKIDATA");
    assertThat(source(CAU_RONG_OSM, "DESCRIPTION")).isEqualTo("WIKIDATA");
    var seedPlace = jdbc.queryForMap("select name, description from places where id = ?::uuid", seed("0002"));
    assertThat(seedPlace).containsEntry("name", "Chùa Cầu").containsEntry("description", seedDescription);
    assertThat(row(CAU_RONG_OSM.toString())).containsEntry("status", "DONE");
    assertThat(row(seed("0002"))).containsEntry("status", "DONE");
    assertThat(userAgents).hasSize(1).allMatch(ua -> ua.startsWith("Voyager/"));

    var detail = get("/api/places/" + CAU_RONG_OSM);
    assertThat(detail.statusCode()).isEqualTo(200);
    assertThat(detail.body()).contains("\"name\":\"Cầu Rồng\"", "\"description\":\"cầu ở Đà Nẵng\"");
  }

  private List<Map<String, Object>> photoCandidates() {
    return jdbc.queryForList(
        "select place_id, source, file_title, status from photo_candidates order by file_title");
  }

  /** TC-007 kết quả 1, 4 (place-coverage). */
  @Test
  void tc007_aP18ImageBecomesAPhotoCandidate() {
    ingestedPlaceWithoutAccents();
    body.set(
        """
        {"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q10"},"labelVi":{"value":"Cầu Rồng"},
           "image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Ch%C3%B9a%20C%E1%BA%A7u.jpg"}}
        ]}}
        """);

    useCase.runOnce();

    assertThat(photoCandidates()).singleElement().satisfies(r -> {
      assertThat(r).containsEntry("place_id", CAU_RONG_OSM.value()).containsEntry("source", "WIKIDATA_P18")
          .containsEntry("file_title", "Chùa Cầu.jpg").containsEntry("status", "PENDING");
    });
    assertThat(queries).singleElement().asString().contains("wdt:P18");
    assertThat(row(CAU_RONG_OSM.toString())).containsEntry("status", "DONE");
  }

  /** TC-007 kết quả 2 và 5 (place-coverage). */
  @Test
  void tc007_foreignImagesAreIgnored_andEveryCommonsImageCounts() {
    ingestedPlaceWithoutAccents();
    body.set(
        """
        {"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q10"},"image":{"value":"http://example.com/x.jpg"}}
        ]}}
        """);
    useCase.runOnce();
    assertThat(photoCandidates()).isEmpty();
    assertThat(row(CAU_RONG_OSM.toString())).containsEntry("status", "DONE");

    jdbc.update("update wikidata_enrichment set status = 'PENDING'");
    clock.advance(Duration.ofSeconds(5));
    body.set(
        """
        {"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q10"},
           "image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/A.jpg"}},
          {"item":{"value":"http://www.wikidata.org/entity/Q10"},
           "image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/B.jpg"}}
        ]}}
        """);
    useCase.runOnce();
    assertThat(photoCandidates()).extracting(r -> r.get("file_title")).containsExactly("A.jpg", "B.jpg");
  }

  /** TC-018 (place-coverage): P373 thành Photo Category; Enrichment lại không tạo dòng trùng. */
  @Test
  void tc018_p373BecomesAPhotoCategoryOnce() {
    ingestedPlaceWithoutAccents();
    body.set(
        """
        {"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q10"},"cat":{"value":"Hai Van Pass"}}
        ]}}
        """);
    useCase.runOnce();
    jdbc.update("update wikidata_enrichment set status = 'PENDING'");
    clock.advance(Duration.ofSeconds(5));
    useCase.runOnce();

    assertThat(jdbc.queryForList("select place_id, source, title, status from photo_categories"))
        .singleElement()
        .satisfies(r -> assertThat(r).containsEntry("place_id", CAU_RONG_OSM.value())
            .containsEntry("source", "WIKIDATA_P373").containsEntry("title", "Hai Van Pass")
            .containsEntry("status", "PENDING"));
    assertThat(queries.getFirst()).contains("wdt:P373");
  }

  /** TC-007 kết quả 3 (place-coverage): V10 đưa Enrichment DONE về PENDING một lần. */
  @Test
  void tc007_v10ResetsDoneRows() {
    flyway.clean();
    // Chỉ migration có phiên bản tới V9: repeatable (seed, ảnh tự soạn) cần bảng của V10.
    org.flywaydb.core.Flyway.configure()
        .configuration(flyway.getConfiguration())
        .target("9")
        .repeatableSqlMigrationPrefix("SKIP_")
        .load()
        .migrate();
    tx.run(() -> places.insertPlace(CAU_RONG_OSM, "Cau Rong", "DA_NANG", null, LocalDate.of(2026, 12, 26)));
    jdbc.update(
        "insert into wikidata_enrichment (place_id, qid, status, attempts, next_attempt_at)"
            + " values (?, 'Q10', 'DONE', 2, now() - interval '1 day')",
        CAU_RONG_OSM.value());

    flyway.migrate();

    assertThat(row(CAU_RONG_OSM.toString())).containsEntry("status", "PENDING").containsEntry("attempts", 0);
  }

  @Test
  void tc025_429KeepsTheAttemptAndWaitsForRetryAfter() {
    ingestedPlaceWithoutAccents();
    status.set(429);

    useCase.runOnce();

    var row = row(CAU_RONG_OSM.toString());
    assertThat(row).containsEntry("status", "PENDING").containsEntry("attempts", 0);
    assertThat(((java.sql.Timestamp) row.get("next_attempt_at")).toInstant())
        .isEqualTo(clock.instant().plusSeconds(120));
  }

  @Test
  void tc025_fiveServerErrorsFailTheRow_whileThePublicApiKeepsAnswering() {
    ingestedPlaceWithoutAccents();
    status.set(500);
    body.set("oops");

    for (int i = 0; i < 5; i++) {
      useCase.runOnce();
      assertThat(get("/api/places").statusCode()).isEqualTo(200);
      clock.advance(Duration.ofMinutes(5));
    }

    var row = row(CAU_RONG_OSM.toString());
    assertThat(row).containsEntry("status", "FAILED").containsEntry("attempts", 5);
    assertThat((String) row.get("last_error")).contains("500");
    assertThat(jdbc.queryForObject("select name from places where id = ?", String.class, CAU_RONG_OSM.value()))
        .isEqualTo("Cau Rong");
  }

  static final class MovableClock extends Clock {
    private Instant now;

    MovableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration by) {
      now = now.plus(by);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}
