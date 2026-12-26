package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.OsmRef;
import vt.voyager.place_service.domain.value.PlaceIdV5;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;

/**
 * Nạp fixture vào seed qua lệnh nội bộ và worker thật: TC-007 (gán vùng, đếm bỏ qua), TC-011
 * (SIMILAR_NEAR, IN_RUN), TC-012 (seed nguyên vẹn, Place ID v5, nạp lại không trùng), TC-014
 * (dataSources, website, trường trống).
 */
class IngestFlowIntegrationTest extends IngestTestSupport {

  private Map<String, Object> run(UUID id) {
    return jdbc.queryForMap("select status, stage, error, counters::text as counters from ingest_runs where id = ?", id);
  }

  private Map<String, Object> candidate(UUID run, String ref) {
    return jdbc.queryForMap(
        "select outcome, reason, place_id, destination_code, cardinality(matches) as matches"
            + " from ingest_candidates where run_id = ? and osm_ref = ?",
        run,
        ref);
  }

  @Test
  void tc007_scanAssignsRegionsAndCountsSkippedPois() {
    UUID id = ingestDaNang();

    var response = get("/internal/ingest-runs/" + id, TOKEN);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .contains("\"status\":\"SUCCEEDED\"", "\"stage\":\"DONE\"", "\"read\":16")
        .contains("\"NO_NAME\":1", "\"NO_CATEGORY\":1", "\"OUT_OF_PROVINCE\":2")
        .contains("\"UNSUPPORTED_GEOMETRY\":1", "\"INVALID_DATA\":0")
        .contains("\"created\":4", "\"merged\":3", "\"ambiguous\":4", "\"failed\":0")
        .contains("\"sourceMd5\":\"", "\"error\":null");
    assertThat(candidate(id, "node/" + DanangMiniFixture.BANH_MI_PHUONG).get("destination_code"))
        .isEqualTo("HOI_AN");
    assertThat(candidate(id, "way/" + DanangMiniFixture.CAU_RONG_WAY).get("destination_code")).isNull();
    Integer stored =
        jdbc.queryForObject("select count(*) from ingest_candidates where run_id = ?", Integer.class, id);
    assertThat(stored).isEqualTo(11);
  }

  @Test
  void tc011_similarNamesAndDuplicatesInTheSourceAreAmbiguous() {
    UUID id = ingestDaNang();

    var tanKy = candidate(id, "node/" + DanangMiniFixture.TAN_KY_2);
    assertThat(tanKy).containsEntry("outcome", "AMBIGUOUS").containsEntry("reason", "SIMILAR_NAME");
    Double similarity =
        jdbc.queryForObject(
            "select similarity(name_key, fold_text('Nhà cổ Tấn Ký 2'))::float8 from places where id = ?::uuid",
            Double.class,
            seed("0004"));
    // Giá trị đo được trên Postgres 16 (pg_trgm): khoảng 0.875.
    assertThat(similarity).isGreaterThanOrEqualTo(0.6);
    for (String ref : List.of("node/" + DanangMiniFixture.CAFE_Z_NODE, "way/" + DanangMiniFixture.CAFE_Z_WAY)) {
      assertThat(candidate(id, ref))
          .containsEntry("outcome", "AMBIGUOUS")
          .containsEntry("reason", "DUPLICATE_IN_SOURCE");
    }
    assertThat(candidate(id, "node/" + DanangMiniFixture.BANH_TRANG_TRAN))
        .containsEntry("outcome", "AMBIGUOUS")
        .containsEntry("reason", "SEED_NAME");
    assertThat(candidate(id, "node/" + DanangMiniFixture.COM_GA_BA_BUOI_2)).containsEntry("outcome", "CREATED");
    Integer seed0015Refs =
        jdbc.queryForObject(
            "select count(*) from place_provider_refs where place_id = ?::uuid", Integer.class, seed("0015"));
    assertThat(seed0015Refs).isZero();
  }

  @Test
  void tc010d_twoNearbyPlacesWithTheSameNameAreAmbiguous() {
    for (double offset : new double[] {-0.00045, 0.00045}) {
      UUID placeId = UUID.randomUUID();
      jdbc.update(
          "insert into places (id, name, province_code, origin, latitude, longitude, coordinates_source,"
              + " data_updated_on) values (?, 'Quán Song Sinh', 'DA_NANG', 'INGEST', ?, ?, 'OSM', current_date)",
          placeId,
          DanangMiniFixture.SONG_SINH_LAT + offset,
          DanangMiniFixture.SONG_SINH_LON);
      jdbc.update("insert into place_category_links values (?, 'RESTAURANT')", placeId);
    }

    UUID id = ingestDaNang();

    var songSinh = candidate(id, "node/" + DanangMiniFixture.SONG_SINH);
    assertThat(songSinh).containsEntry("outcome", "AMBIGUOUS").containsEntry("reason", "MULTIPLE_MATCHES");
    assertThat(songSinh.get("matches")).isEqualTo(2);
  }

  @Test
  void tc012_seedStaysIntactIdsAreV5AndReingestingCreatesNothing() {
    String snapshotSql =
        "select string_agg(id || '|' || name || '|' || coalesce(description, '') || '|'"
            + " || coalesce(address, '') || '|' || coalesce(ticket_price_min_vnd::text, ''), ';' order by id)"
            + " from places where origin = 'SEED'";
    String before = jdbc.queryForObject(snapshotSql, String.class);

    UUID first = ingestDaNang();

    assertThat(jdbc.queryForObject(snapshotSql, String.class)).isEqualTo(before);
    assertThat(jdbc.queryForObject("select count(*) from places where origin = 'SEED'", Integer.class))
        .isEqualTo(38);
    UUID quanMot = PlaceIdV5.of(new OsmRef(OsmRef.Type.NODE, DanangMiniFixture.QUAN_MOT)).value();
    // Tính độc lập bằng uuid.uuid5 của Python (PlaceIdV5Test).
    assertThat(quanMot).isEqualTo(UUID.fromString("b82c8786-8cb1-55e9-a471-942f0a5d9f85"));
    assertThat(jdbc.queryForObject("select origin from places where id = ?", String.class, quanMot))
        .isEqualTo("INGEST");
    assertThat(candidate(first, "node/" + DanangMiniFixture.QUAN_MOT).get("place_id")).isEqualTo(quanMot);
    Integer places = jdbc.queryForObject("select count(*) from places", Integer.class);
    Integer refs = jdbc.queryForObject("select count(*) from place_provider_refs", Integer.class);

    UUID second = ingestDaNang();

    assertThat(run(second).get("counters").toString()).contains("\"created\": 0");
    assertThat(jdbc.queryForObject("select count(*) from places", Integer.class)).isEqualTo(places);
    assertThat(jdbc.queryForObject("select count(*) from place_provider_refs", Integer.class)).isEqualTo(refs);
    assertThat(jdbc.queryForObject(snapshotSql, String.class)).isEqualTo(before);
  }

  @Test
  void tc014_publicApiShowsDataSourcesWebsiteAndEmptyFields() {
    ingestDaNang();

    var banhMi = get("/api/places/" + seed("0014"));
    assertThat(banhMi.body())
        .contains("\"dataSources\":[\"OSM\"]", "\"name\":\"Bánh mì Phượng\"")
        .contains("\"description\":\"Tiệm bánh mì nổi tiếng của Hội An.\"")
        .contains("\"latitude\":15.8795");
    var faifo = get("/api/places/" + seed("0017"));
    assertThat(faifo.body()).contains("\"dataSources\":[\"OSM\"]");
    UUID quanMot = PlaceIdV5.of(new OsmRef(OsmRef.Type.NODE, DanangMiniFixture.QUAN_MOT)).value();
    var created = get("/api/places/" + quanMot);
    assertThat(created.statusCode()).isEqualTo(200);
    assertThat(created.body())
        .contains("\"dataSources\":[\"OSM\"]", "\"description\":null")
        .contains("\"website\":\"https://quanmot.example.vn\"", "\"address\":\"12 Trần Phú, Hải Châu\"")
        .contains("\"known\":true");
    UUID quanJs = PlaceIdV5.of(new OsmRef(OsmRef.Type.NODE, DanangMiniFixture.QUAN_JS)).value();
    assertThat(get("/api/places/" + quanJs).body()).contains("\"website\":null", "\"address\":null");
    var untouched = get("/api/places/" + seed("0005"));
    assertThat(untouched.body()).contains("\"dataSources\":[]");
    var search = get("/api/places?q=qu%C3%A1n%20m%E1%BB%99t");
    assertThat(search.body()).contains("[TEST] Quán Một", "\"dataSources\":[\"OSM\"]");
    for (var body : List.of(banhMi.body(), created.body(), untouched.body(), search.body())) {
      assertThat(body).doesNotContain("osmRef", "externalId", "provider\"", "node/");
    }
  }

  @Test
  void tc027_reloadingTheSeedKeepsFieldsFilledFromOsm() throws java.io.IOException {
    ingestDaNang();
    String seedSql =
        new org.springframework.core.io.ClassPathResource("db/migration/R__place_seed.sql")
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

    jdbc.execute(seedSql);

    var banhMi =
        jdbc.queryForMap(
            "select latitude::float8 as lat, coordinates_source,"
                + " (select count(*) from opening_periods o where o.place_id = p.id) as periods"
                + " from places p where id = ?::uuid",
            seed("0014"));
    assertThat(banhMi).containsEntry("lat", 15.8795).containsEntry("coordinates_source", "OSM");
    assertThat(((Number) banhMi.get("periods")).intValue()).isEqualTo(7);
    // Seed có giờ riêng (0001) vẫn được nạp lại từ file seed.
    assertThat(
            jdbc.queryForObject(
                "select count(*) from opening_periods where place_id = ?::uuid", Integer.class, seed("0001")))
        .isEqualTo(7);
  }

  @Test
  void tc018_reportListsCandidatesByOutcome() {
    UUID id = ingestDaNang();

    var ambiguous = get("/internal/ingest-runs/" + id + "/candidates?outcome=AMBIGUOUS&size=2", TOKEN);
    assertThat(ambiguous.statusCode()).isEqualTo(200);
    assertThat(ambiguous.body()).contains("\"total\":4", "\"size\":2", "\"page\":0", "\"reason\":");
    var created = get("/internal/ingest-runs/" + id + "/candidates?outcome=CREATED&page=0", TOKEN);
    assertThat(created.body()).contains("\"total\":4", "\"placeId\":\"", "[TEST] Quán Một", "\"categories\":[\"RESTAURANT\"]");
    var merged = get("/internal/ingest-runs/" + id + "/candidates?outcome=MERGED", TOKEN);
    assertThat(merged.body()).contains("\"total\":3", seed("0106"));
    var skipped = get("/internal/ingest-runs/" + id + "/candidates?outcome=SKIPPED", TOKEN);
    assertThat(skipped.body()).contains("\"total\":0", "\"items\":[]");
  }
}
