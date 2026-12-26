package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.application.usecase.CommonsPhotoResolverUseCase;
import vt.voyager.place_service.domain.port.CommonsCategoryClient;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.PhotoCategoryStatus;

/** TC-018 phần integration và TC-013 phần {@code categories} (place-coverage). */
class PhotoCategoryIntegrationTest extends CoverageTestSupport {
  static final String LO_LO_CHAI = "node/7962462262";

  @Autowired PhotoCandidateRepository queue;
  @Autowired PhotoCategoryRepository categories;
  @Autowired TransactionRunner tx;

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
                  600,
                  "image/jpeg",
                  "cc-by-4.0",
                  false,
                  "Tác giả A"));
        }
        return found;
      };
  final CommonsCategoryClient members =
      (category, limit) ->
          category.title().equals("Lô Lô Chải")
              ? Optional.of(List.of(CommonsFileName.parse("LLC test 1.jpg").orElseThrow(), CommonsFileName.parse("LLC test 2.jpg").orElseThrow()))
              : Optional.empty();

  @Test
  void anOsmCategoryTagIsQueuedOnce_expandedIntoCandidates_andCounted() {
    ingestDaNang();
    ingestDaNang();

    String llc = placeIdOf(LO_LO_CHAI);
    assertThat(jdbc.queryForObject("select commons_category from ingest_candidates where osm_ref = ? limit 1", String.class, LO_LO_CHAI))
        .isEqualTo("Lô Lô Chải");
    assertThat(jdbc.queryForList("select place_id::text, source, title, status from photo_categories"))
        .singleElement()
        .satisfies(r -> assertThat(r).containsEntry("place_id", llc).containsEntry("source", "OSM_TAG")
            .containsEntry("title", "Lô Lô Chải").containsEntry("status", "PENDING"));
    assertThat(ingest.photoCoverage().categories().get(PhotoCategoryStatus.PENDING)).isEqualTo(1L);

    resolver(60).runOnce();

    assertThat(jdbc.queryForMap("select status, files_found from photo_categories"))
        .containsEntry("status", "EXPANDED").containsEntry("files_found", 2);
    assertThat(
            jdbc.queryForList(
                "select file_title from photo_candidates where place_id = ?::uuid and source = 'COMMONS_CATEGORY'",
                String.class,
                llc))
        .containsExactlyInAnyOrder("LLC test 1.jpg", "LLC test 2.jpg");
    // Lượt sau: các file được duyệt; thứ tự Commons trả (mới trước) thành thứ tự ảnh trong gallery.
    resolver(120).runOnce();
    assertThat(
            jdbc.queryForList(
                "select c.file_title from photo_candidates c join place_photos p on p.id = c.photo_id"
                    + " where c.place_id = ?::uuid and c.source = 'COMMONS_CATEGORY' order by p.position",
                String.class,
                llc))
        .containsExactly("LLC test 1.jpg", "LLC test 2.jpg");
    var coverage = ingest.photoCoverage();
    assertThat(coverage.categories().get(PhotoCategoryStatus.EXPANDED)).isEqualTo(1L);
  }

  private CommonsPhotoResolverUseCase resolver(long secondsAhead) {
    return new CommonsPhotoResolverUseCase(
        queue,
        categories,
        commons,
        members,
        tx,
        Clock.fixed(Instant.now().plusSeconds(secondsAhead), ZoneOffset.UTC),
        20,
        List.of("https://commons.wikimedia.org/", "https://upload.wikimedia.org/"),
        UUID::randomUUID,
        50);
  }
}
