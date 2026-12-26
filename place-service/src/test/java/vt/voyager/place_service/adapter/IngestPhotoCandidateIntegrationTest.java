package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** TC-006 (place-coverage): Ingest Run tạo Photo Candidate {@code OSM_TAG} từ thẻ Commons. */
class IngestPhotoCandidateIntegrationTest extends CoverageTestSupport {
  static final String CAU_RONG = "way/694831926";
  static final String PEAK = "node/9000000101";

  @Test
  void anOsmCommonsTagBecomesOnePendingCandidate_andReingestAddsNothing() {
    ingestDaNang();

    assertThat(
            jdbc.queryForObject(
                "select commons_file from ingest_candidates where osm_ref = ?", String.class, CAU_RONG))
        .isEqualTo("Cau Rong.jpg");
    var peak = jdbc.queryForMap("select commons_file, outcome from ingest_candidates where osm_ref = ?", PEAK);
    assertThat(peak).containsEntry("commons_file", null).containsEntry("outcome", "CREATED");

    var rows = jdbc.queryForList("select place_id::text, source, file_title, status, attempts from photo_candidates");
    assertThat(rows).singleElement().satisfies(r -> {
      assertThat(r.get("place_id")).isEqualTo(seed("0106"));
      assertThat(r).containsEntry("source", "OSM_TAG").containsEntry("file_title", "Cau Rong.jpg")
          .containsEntry("status", "PENDING").containsEntry("attempts", 0);
    });

    ingestDaNang();

    assertThat(jdbc.queryForObject("select count(*) from photo_candidates", Integer.class)).isEqualTo(1);
  }
}
