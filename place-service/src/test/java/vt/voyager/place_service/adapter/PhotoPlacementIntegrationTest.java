package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import vt.voyager.place_service.adapter.inbound.scheduler.CommonsPhotoScheduler;
import vt.voyager.place_service.application.usecase.CommonsPhotoResolverUseCase;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PlaceId;

/** TC-009 phần integration, TC-008 (Commons tắt) và ADR-023 (pool 4), place-coverage. */
class PhotoPlacementIntegrationTest extends IngestTestSupport {
  static final PlaceId PHO_CO = new PlaceId(UUID.fromString(seed("0001")));
  static final List<String> PREFIXES =
      List.of("https://commons.wikimedia.org/", "https://upload.wikimedia.org/");

  @Autowired PhotoCandidateRepository queue;
  @Autowired TransactionRunner tx;
  @Autowired ApplicationContext context;

  @Autowired
  @Qualifier("ingestTaskScheduler")
  ThreadPoolTaskScheduler ingestTaskScheduler;

  final Instant now = Instant.parse("2026-12-26T01:00:00Z");
  final CommonsClient commons =
      files -> {
        Map<CommonsFileName, CommonsFile> found = new HashMap<>();
        for (CommonsFileName f : files) {
          String slug = f.title().replace(' ', '_');
          found.put(
              f,
              new CommonsFile(
                  f.title(),
                  "https://commons.wikimedia.org/wiki/File:" + slug,
                  "https://upload.wikimedia.org/wikipedia/commons/a/ab/" + slug,
                  "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/" + slug + "/500px-" + slug,
                  900,
                  "image/png",
                  "cc-by-sa-4.0",
                  false,
                  "<b>Tác&nbsp;giả</b> X"));
        }
        return found;
      };

  CommonsPhotoResolverUseCase resolver() {
    return new CommonsPhotoResolverUseCase(
        queue, commons, tx, Clock.fixed(now, ZoneOffset.UTC), 20, PREFIXES, UUID::randomUUID);
  }

  static CommonsFileName name(String title) {
    return CommonsFileName.parse(title).orElseThrow();
  }

  @Test
  void twoCandidatesOfOnePlaceGetPositionsTenAndEleven() {
    Map<String, Object> seedPhoto = jdbc.queryForMap("select * from place_photos where place_id = ?", PHO_CO.value());
    assertThat(queue.enqueue(PHO_CO, PhotoCandidateSource.OSM_TAG, name("Hoi An A.jpg"), null, now)).isTrue();
    assertThat(queue.enqueue(PHO_CO, PhotoCandidateSource.WIKIDATA_P18, name("Hoi An B.jpg"), null, now)).isTrue();
    assertThat(queue.enqueue(PHO_CO, PhotoCandidateSource.WIKIDATA_P18, name("Hoi An A.jpg"), null, now)).isFalse();

    assertThat(resolver().runOnce()).isTrue();

    var photos =
        jdbc.queryForList(
            "select position, source, status, author, license, license_url, display_source_url"
                + " from place_photos where place_id = ? order by position",
            PHO_CO.value());
    assertThat(photos).extracting(r -> r.get("position")).containsExactly(0, 10, 11);
    // WIKIDATA_P18 được xử lý trước OSM_TAG (ADR-019), nên "B" ở vị trí 10, "A" ở 11.
    assertThat(photos.get(2))
        .containsEntry("source", "WIKIMEDIA_COMMONS")
        .containsEntry("status", "PENDING")
        .containsEntry("author", "Tác giả X")
        .containsEntry("license", "CC-BY-SA-4.0")
        .containsEntry("license_url", "https://creativecommons.org/licenses/by-sa/4.0/")
        .containsEntry("display_source_url", "https://upload.wikimedia.org/wikipedia/commons/a/ab/Hoi_An_A.jpg");
    var candidates =
        jdbc.queryForList(
            "select c.status, c.file_title, c.photo_id, p.position from photo_candidates c"
                + " join place_photos p on p.id = c.photo_id where c.place_id = ? order by p.position",
            PHO_CO.value());
    assertThat(candidates).hasSize(2).allSatisfy(r -> assertThat(r.get("status")).isEqualTo("RESOLVED"));
    assertThat(jdbc.queryForMap("select * from place_photos where place_id = ? and position = 0", PHO_CO.value()))
        .isEqualTo(seedPhoto);
  }

  @Test
  void duplicatesAndUnknownPlacesAreHandledInTheDatabase() {
    queue.enqueue(PHO_CO, PhotoCandidateSource.OSM_TAG, name("Boat by the water - Hoi An (16922189291).jpg"), null, now);
    var unknown = new PlaceId(UUID.fromString("7e570000-0000-4000-8000-00000000ffff"));
    assertThat(queue.enqueue(unknown, PhotoCandidateSource.OSM_TAG, name("X.jpg"), null, now)).isFalse();

    resolver().runOnce();

    assertThat(jdbc.queryForMap("select status, reason, photo_id from photo_candidates where place_id = ?", PHO_CO.value()))
        .containsEntry("status", "REJECTED")
        .containsEntry("reason", "DUPLICATE")
        .containsEntry("photo_id", null);
    assertThat(jdbc.queryForObject("select count(*) from place_photos where place_id = ?", Integer.class, PHO_CO.value()))
        .isEqualTo(1);
  }

  @Test
  void curatedHintTakenFallsBackToThree() {
    queue.enqueue(PHO_CO, PhotoCandidateSource.CURATED, name("Curated.jpg"), 0, now);
    resolver().runOnce();
    assertThat(
            jdbc.queryForObject(
                "select p.position from photo_candidates c join place_photos p on p.id = c.photo_id"
                    + " where c.place_id = ?",
                Integer.class,
                PHO_CO.value()))
        .isEqualTo(3);
  }

  @Test
  void retriesAndFailuresAreStored() {
    queue.enqueue(PHO_CO, PhotoCandidateSource.OSM_TAG, name("Retry.jpg"), null, now);
    UUID id = jdbc.queryForObject("select id from photo_candidates", UUID.class);
    assertThat(queue.claimBatch(10, now.minusSeconds(1))).isEmpty();
    assertThat(queue.claimBatch(10, now)).singleElement().satisfies(c -> assertThat(c.attempts()).isZero());

    queue.retry(id, 2, now.plusSeconds(60), "ERROR x");
    assertThat(queue.claimBatch(10, now)).isEmpty();
    assertThat(queue.claimBatch(10, now.plusSeconds(60))).singleElement().satisfies(c -> assertThat(c.attempts()).isEqualTo(2));

    queue.fail(id, 5, "ERROR y");
    assertThat(jdbc.queryForMap("select status, reason, attempts from photo_candidates"))
        .containsEntry("status", "FAILED")
        .containsEntry("reason", "ERROR y")
        .containsEntry("attempts", 5);
    assertThat(queue.claimBatch(10, now.plusSeconds(3600))).isEmpty();
  }

  @Test
  void commonsDisabledHasNoSchedulerAndPoolHasFourThreads() {
    assertThat(context.getBeansOfType(CommonsPhotoScheduler.class)).isEmpty();
    assertThat(ingestTaskScheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(4);
  }
}
