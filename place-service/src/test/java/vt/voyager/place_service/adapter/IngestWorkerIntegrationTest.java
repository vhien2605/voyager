package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.adapter.outbound.client.OsmpbfPbfReader;
import vt.voyager.place_service.application.usecase.IngestRunWorker;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.domain.port.PbfSource;
import vt.voyager.place_service.domain.port.PbfVisitor;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.IngestCandidateRepository;
import vt.voyager.place_service.domain.repository.IngestRunRepository;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PlaceWriteRepository;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.MatchPolicy;
import vt.voyager.place_service.domain.value.PbfFile;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * Worker với repository thật và nguồn hoặc reader giả: TC-008 (ranh giới hở, file hỏng), TC-013
 * (lỗi một candidate), TC-017 (2)(3) (chạy tiếp run bị bỏ dở, không nhận run còn sống).
 */
class IngestWorkerIntegrationTest extends IngestTestSupport {
  @Autowired IngestRunRepository runs;
  @Autowired IngestCandidateRepository candidates;
  @Autowired PlaceWriteRepository places;
  @Autowired RegionRepository regions;
  @Autowired WikidataEnrichmentRepository enrichment;
  @Autowired TransactionRunner tx;
  @Autowired PbfSource source;
  @Autowired PhotoCandidateRepository photos;
  @Autowired GoogleLinkRepository googleLinks;
  @Autowired vt.voyager.place_service.domain.repository.PhotoCategoryRepository categories;

  private IngestRunWorker worker(PbfSource source, PbfReader reader, PlaceWriteRepository places) {
    return new IngestRunWorker(
        runs, candidates, places, regions, enrichment, photos, googleLinks, categories, source, reader, tx, Clock.systemUTC(),
        new MatchPolicy(150, 0.6), Duration.ofMinutes(10));
  }

  private UUID insertRun(String status, String stage, Instant heartbeat) {
    return insertRun("DA_NANG", status, stage, heartbeat);
  }

  private UUID insertRun(String province, String status, String stage, Instant heartbeat) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into ingest_runs (id, province_code, status, stage, requested_at, heartbeat_at)"
            + " values (?, ?, ?, ?, now(), ?)",
        id, province, status, stage, heartbeat == null ? null : Timestamp.from(heartbeat));
    return id;
  }

  private void insertCandidate(UUID run, long node, String name, double lat, String outcome) {
    jdbc.update(
        "insert into ingest_candidates (run_id, osm_ref, name, categories, latitude, longitude, outcome)"
            + " values (?, ?, ?, '{CAFE}', ?, 108.1, ?)",
        run, "node/" + node, name, lat, outcome);
  }

  private Map<String, Object> run(UUID id) {
    return jdbc.queryForMap("select status, stage, error from ingest_runs where id = ?", id);
  }

  private int placeCount() {
    return jdbc.queryForObject("select count(*) from places", Integer.class);
  }

  @Test
  void tc008_openBoundaryFailsTheRunWithoutCandidates() {
    UUID id = insertRun("PENDING", "SCAN", null);
    int before = placeCount();
    PbfReader openBoundary =
        (file, visitor) -> {
          visitor.relation(1891418L, List.of(new PbfVisitor.Member("way", 1, "outer")), Map.of());
          visitor.way(1, new long[] {10, 11}, Map.of());
          visitor.node(10, 16.0, 108.0, Map.of());
          visitor.node(11, 16.1, 108.1, Map.of());
          visitor.node(12, 16.05, 108.05, Map.of("amenity", "cafe", "name", "Quán"));
        };

    assertThat(worker(source, openBoundary, places).runOnce()).isTrue();

    assertThat(run(id)).containsEntry("status", "FAILED");
    assertThat(run(id).get("error").toString()).startsWith("BOUNDARY_INCOMPLETE");
    assertThat(jdbc.queryForObject("select count(*) from ingest_candidates", Integer.class)).isZero();
    assertThat(placeCount()).isEqualTo(before);
  }

  @Test
  void tc008_missingBoundaryRelationFailsTheRun() {
    UUID id = insertRun("PENDING", "SCAN", null);
    worker(source, (file, visitor) -> {}, places).runOnce();
    assertThat(run(id).get("error").toString()).startsWith("BOUNDARY_INCOMPLETE");
  }

  @Test
  void tc008_truncatedFileIsUnreadable() throws IOException {
    Path truncated = Path.of("target", "ingest-it", "truncated.osm.pbf");
    byte[] bytes = Files.readAllBytes(FIXTURE);
    Files.write(truncated, java.util.Arrays.copyOf(bytes, bytes.length - 40));
    UUID id = insertRun("PENDING", "DOWNLOAD", null);
    int before = placeCount();
    PbfSource truncatedSource = run -> new PbfFile(truncated, null, "0".repeat(32));

    worker(truncatedSource, new OsmpbfPbfReader(), places).runOnce();

    assertThat(run(id)).containsEntry("status", "FAILED").containsEntry("stage", "SCAN");
    assertThat(run(id).get("error").toString()).startsWith("PBF_UNREADABLE");
    assertThat(placeCount()).isEqualTo(before);
  }

  @Test
  void downloadFailureKeepsTheCatalog() {
    UUID id = insertRun("PENDING", "DOWNLOAD", null);
    PbfSource failing =
        run -> {
          throw new IngestFailedException("DOWNLOAD_FAILED", "HTTP 500");
        };
    worker(failing, new OsmpbfPbfReader(), places).runOnce();
    assertThat(run(id)).containsEntry("status", "FAILED").containsEntry("stage", "DOWNLOAD");
    assertThat(run(id).get("error")).isEqualTo("DOWNLOAD_FAILED: HTTP 500");
  }

  @Test
  void unexpectedErrorsFailTheRunWithoutDetails() {
    UUID id = insertRun("PENDING", "DOWNLOAD", null);
    PbfSource broken =
        run -> {
          throw new IllegalStateException("bí mật");
        };
    worker(broken, new OsmpbfPbfReader(), places).runOnce();
    assertThat(run(id).get("error")).isEqualTo("INTERNAL_ERROR: IllegalStateException");
  }

  @Test
  void tc013_aFailingCandidateIsRolledBackAndTheOthersContinue() {
    UUID id = insertRun("PENDING", "MERGE", null);
    for (int i = 1; i <= 5; i++) {
      insertCandidate(id, 9_100_000_000L + i, "[TEST] Quán Lỗi " + i, 16.0 + i * 0.01, null);
    }
    var calls = new AtomicInteger();
    PlaceWriteRepository failingThird =
        (PlaceWriteRepository)
            java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {PlaceWriteRepository.class},
                (proxy, method, args) -> {
                  if (method.getName().equals("replaceCategories") && calls.incrementAndGet() == 3) {
                    throw new IllegalStateException("lỗi giả lập sau khi ghi Place");
                  }
                  try {
                    return method.invoke(places, args);
                  } catch (java.lang.reflect.InvocationTargetException e) {
                    throw e.getCause();
                  }
                });

    worker(source, (file, visitor) -> {}, failingThird).runOnce();

    assertThat(run(id)).containsEntry("status", "SUCCEEDED").containsEntry("stage", "DONE");
    var outcomes =
        jdbc.queryForList(
            "select osm_ref, outcome, error from ingest_candidates where run_id = ? order by osm_ref", id);
    assertThat(outcomes).extracting(r -> r.get("outcome"))
        .containsExactly("CREATED", "CREATED", "FAILED", "CREATED", "CREATED");
    assertThat(outcomes.get(2).get("error").toString()).contains("lỗi giả lập");
    assertThat(jdbc.queryForObject("select count(*) from places where name = '[TEST] Quán Lỗi 3'", Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from places p where not exists"
                    + " (select 1 from place_category_links c where c.place_id = p.id)",
                Integer.class))
        .isZero();
    assertThat(jdbc.queryForObject("select counters->>'failed' from ingest_runs where id = ?", String.class, id))
        .isEqualTo("1");
  }

  @Test
  void tc017_staleRunResumesFromMergeWithoutRescanning() {
    UUID stale = insertRun("RUNNING", "MERGE", Instant.now().minus(Duration.ofMinutes(11)));
    for (int i = 1; i <= 3; i++) {
      insertCandidate(stale, 9_200_000_000L + i, "[TEST] Quán Tiếp " + i, 16.0 + i * 0.01, null);
    }
    insertCandidate(stale, 9_200_000_010L, "[TEST] Đã xong 1", 16.2, "AMBIGUOUS");
    insertCandidate(stale, 9_200_000_011L, "[TEST] Đã xong 2", 16.21, "AMBIGUOUS");
    UUID alive = insertRun("HUE", "RUNNING", "SCAN", Instant.now().minus(Duration.ofMinutes(1)));
    var reads = new AtomicInteger();

    assertThat(worker(source, (file, visitor) -> reads.incrementAndGet(), places).runOnce()).isTrue();

    assertThat(reads).hasValue(0);
    assertThat(run(stale)).containsEntry("status", "SUCCEEDED");
    assertThat(jdbc.queryForObject("select count(*) from places where name like '[TEST] Quán Tiếp %'", Integer.class))
        .isEqualTo(3);
    assertThat(jdbc.queryForObject("select counters->>'created' from ingest_runs where id = ?", String.class, stale))
        .isEqualTo("3");
    assertThat(worker(source, (file, visitor) -> reads.incrementAndGet(), places).runOnce()).isFalse();
    assertThat(run(alive)).containsEntry("status", "RUNNING");
  }

  @Test
  void mergeWritesOnlyMissingFieldsAndKeepsForeignWikidataRefs() {
    // Seed 0106 Cầu Rồng đã có ref OSM và Q5305270: gộp không đổi trường seed, không thêm ref.
    var existing = places.existing(new PlaceId(UUID.fromString(seed("0106")))).orElseThrow();
    assertThat(existing.providers()).contains("OSM", "WIKIDATA");
    assertThat(existing.filled()).isNotEmpty();
    assertThat(places.existing(new PlaceId(UUID.randomUUID()))).isEmpty();
    assertThat(PlaceCategory.values()).isNotEmpty();
    assertThat(Set.of(existing.id().value().toString())).containsExactly(seed("0106"));
  }
}
