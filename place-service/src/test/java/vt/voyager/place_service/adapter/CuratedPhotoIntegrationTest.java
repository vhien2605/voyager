package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.application.usecase.CommonsPhotoResolverUseCase;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;

/** TC-010 (place-coverage): danh sách ảnh tự soạn, Photo Candidate CURATED và vị trí 0. */
class CuratedPhotoIntegrationTest extends CoverageTestSupport {
  static final String LO_LO_CHAI = "node/7962462262";
  static final String LLC_FILE = "Lô Lô Chải 2022 - NKS.jpg";

  @Autowired PhotoCandidateRepository queue;
  @Autowired TransactionRunner tx;

  final StepClock clock = new StepClock(Instant.parse("2026-12-26T01:00:00Z"));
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
                  4000,
                  "image/jpeg",
                  "cc-by-sa-4.0",
                  false,
                  "<a href=\"//commons.wikimedia.org/wiki/User:NKSTTSSHNVN\">NKSTTSSHNVN</a>"));
        }
        return found;
      };

  CommonsPhotoResolverUseCase resolver() {
    return new CommonsPhotoResolverUseCase(
        queue,
        commons,
        tx,
        clock,
        20,
        List.of("https://commons.wikimedia.org/", "https://upload.wikimedia.org/"),
        UUID::randomUUID);
  }

  @Test
  void theCuratedListHasEightRowsInPositionsZeroToTwo() {
    var rows = jdbc.queryForList("select osm_ref, file_title, position from curated_place_photos");
    assertThat(rows)
        .extracting(r -> r.get("osm_ref"), r -> r.get("file_title"), r -> r.get("position"))
        .containsExactlyInAnyOrder(
            tuple("way/504649258", "Lung Cu flag tower of Ha Giang in 2014 03.jpg", 0),
            tuple("node/7962462262", LLC_FILE, 0),
            tuple("node/4948016990", "Mã Pí Lèng Pass, Vietnam.jpg", 0),
            tuple("node/7961606192", "Cho Pho Co Dong Van in 2014.jpg", 0),
            tuple("way/853584056", "Covered market of Dong Van in 2014.jpg", 0),
            tuple("way/855231823", "Nhà trình tường ở Lũng Cẩm - NKS.jpg", 0),
            tuple("node/5388531822", "Quản Bạ, Vietnam - 1.jpg", 0),
            tuple("way/466418347", "Fortress on top of the Hai Van Pass - Hải Vân Quan (2024) - img 17.jpg", 0));
  }

  @Test
  void aCuratedPhotoIsQueuedOnceThePlaceExists_andLandsAtPositionZero() {
    var resolver = resolver();
    resolver.runOnce();
    assertThat(jdbc.queryForObject("select count(*) from photo_candidates where source = 'CURATED'", Integer.class))
        .isZero();

    ingestDaNang();
    clock.advance(Duration.ofSeconds(3));
    resolver.runOnce();

    var curated = jdbc.queryForList("select file_title, position_hint, status from photo_candidates where source = 'CURATED'");
    assertThat(curated).singleElement().satisfies(r -> {
      assertThat(r).containsEntry("file_title", LLC_FILE).containsEntry("position_hint", 0)
          .containsEntry("status", "RESOLVED");
    });

    clock.advance(Duration.ofSeconds(3));
    resolver.runOnce();
    assertThat(jdbc.queryForObject("select count(*) from photo_candidates where source = 'CURATED'", Integer.class))
        .isEqualTo(1);

    var photo =
        jdbc.queryForMap(
            "select position, author, license from place_photos where place_id = ?::uuid", placeIdOf(LO_LO_CHAI));
    assertThat(photo).containsEntry("position", 0).containsEntry("author", "NKSTTSSHNVN")
        .containsEntry("license", "CC-BY-SA-4.0");
  }

  static final class StepClock extends Clock {
    private Instant now;

    StepClock(Instant now) {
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
