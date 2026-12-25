package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.adapter.ApiTestSupport;

/** TC-013, TC-014, TC-019 (b): seed thật đủ ngưỡng, nạp lại không đổi ID, đổi link ảnh thì nhập lại. */
class SeedIntegrationTest extends ApiTestSupport {

  static final List<String> CATEGORIES =
      List.of("ATTRACTION", "RESTAURANT", "CAFE", "BEACH", "CULTURE", "ENTERTAINMENT", "HOTEL");

  @Autowired TransactionTemplate tx;

  @Test
  void seedMeetsTheCatalogueThresholds() {
    Integer places = jdbc.queryForObject("select count(*) from places", Integer.class);
    assertThat(places).isBetween(30, 50);

    for (String category : CATEGORIES) {
      Integer count =
          jdbc.queryForObject(
              "select count(*) from place_category_links where category = ?",
              Integer.class,
              category);
      assertThat(count).as(category).isGreaterThanOrEqualTo(3);
    }
    for (String area : List.of("DA_NANG", "HOI_AN")) {
      Integer count =
          jdbc.queryForObject("select count(*) from places where area = ?", Integer.class, area);
      assertThat(count).as(area).isGreaterThanOrEqualTo(10);
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from places p where not exists"
                    + " (select 1 from place_category_links c where c.place_id = p.id)",
                Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from places where latitude is not null"
                    + " and coordinates_source not in ('OSM', 'WIKIDATA')",
                Integer.class))
        .isZero();
  }

  @Test
  void hoiAnAncientTownIsInTheSeed() {
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            "select p.area, c.category from places p join place_category_links c on c.place_id = p.id"
                + " where p.name = 'Phố cổ Hội An'");

    assertThat(rows).extracting(r -> r.get("area")).containsOnly("HOI_AN");
    assertThat(rows).extracting(r -> r.get("category")).contains("CULTURE");
  }

  @Test
  void reloadingTheSeedKeepsEveryPlaceId() throws IOException {
    List<Map<String, Object>> before = jdbc.queryForList("select id, name from places order by id");
    Map<String, Integer> counts = tableCounts();
    String seed =
        new ClassPathResource("db/migration/R__place_seed.sql")
            .getContentAsString(StandardCharsets.UTF_8);
    Object firstId = before.getFirst().get("id");

    tx.executeWithoutResult(
        status -> {
          jdbc.execute(seed);
          // Mô phỏng sửa mô tả trong seed rồi nạp lại: chạy lại seed với mô tả mới.
          jdbc.update("update places set description = 'tạm' where id = ?", firstId);
          jdbc.execute(seed);
          status.setRollbackOnly();
        });
    tx.executeWithoutResult(status -> jdbc.execute(seed));

    assertThat(jdbc.queryForList("select id, name from places order by id")).isEqualTo(before);
    assertThat(tableCounts()).isEqualTo(counts);
    assertThat(
            jdbc.queryForObject(
                "select description from places where id = ?", String.class, firstId))
        .isNotEqualTo("tạm");
  }

  static final String OLD_TOWN = "3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001";

  @Test
  void seedCarriesVerifiedCcPhotosWaitingForImport() {
    assertThat(
            jdbc.queryForObject(
                "select count(distinct place_id) from place_photos", Integer.class))
        .isGreaterThanOrEqualTo(5);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from place_photos where place_id = ?::uuid",
                Integer.class,
                OLD_TOWN))
        .isGreaterThanOrEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from place_photos where status <> 'PENDING'", Integer.class))
        .isZero();
  }

  @Test
  void changedSourceLinkInTheSeedSendsThePhotoBackToPending() throws IOException {
    String seed =
        new ClassPathResource("db/migration/R__place_seed.sql")
            .getContentAsString(StandardCharsets.UTF_8);
    jdbc.update(
        "update place_photos set status = 'STORED', thumb_key = 'k-thumb', display_key = 'k-display',"
            + " attempts = 2 where place_id = ?::uuid",
        OLD_TOWN);
    try {
      // Seed không đổi: ảnh đã lưu giữ nguyên.
      jdbc.execute(seed);
      assertThat(photoStatus()).containsOnly("STORED/2");
      assertThat(JsonPath.<List<Object>>read(get("/api/places/" + OLD_TOWN).body(), "$.photos"))
          .isNotEmpty();

      // Dòng trong DB mang link cũ, tức là seed vừa đổi link (TC-019 b).
      jdbc.update(
          "update place_photos set display_source_url = 'https://old.example/x.jpg'"
              + " where place_id = ?::uuid",
          OLD_TOWN);
      jdbc.execute(seed);

      assertThat(photoStatus()).containsOnly("PENDING/0");
      assertThat(JsonPath.<List<Object>>read(get("/api/places/" + OLD_TOWN).body(), "$.photos"))
          .isEmpty();
    } finally {
      jdbc.update(
          "update place_photos set status = 'PENDING', thumb_key = null, display_key = null,"
              + " attempts = 0 where place_id = ?::uuid",
          OLD_TOWN);
    }
  }

  private List<String> photoStatus() {
    return jdbc.queryForList(
        "select status || '/' || attempts from place_photos where place_id = ?::uuid",
        String.class,
        OLD_TOWN);
  }

  private Map<String, Integer> tableCounts() {
    return Map.of(
        "places", count("places"),
        "place_category_links", count("place_category_links"),
        "opening_periods", count("opening_periods"),
        "place_provider_refs", count("place_provider_refs"),
        "place_photos", count("place_photos"));
  }

  private Integer count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }
}
