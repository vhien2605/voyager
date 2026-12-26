package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.ingest.fixture.CoverageFixture;

/** TC-002 (place-coverage): danh mục mới qua nạp và API công khai (FR-001, FR-002). */
class PlaceCoverageCategoryIntegrationTest extends CoverageTestSupport {

  private List<String> names(String query) {
    var response = get("/api/places?size=50&" + query);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return JsonPath.read(response.body(), "$.items[*].name");
  }

  private List<String> categories(String placeId) {
    return jdbc.queryForList(
        "select category from place_category_links where place_id = ?::uuid order by category",
        String.class,
        placeId);
  }

  @Test
  void newCategoriesAreFilterableAfterIngest() {
    UUID run = ingestDaNang();
    assertThat(get("/internal/ingest-runs/" + run, TOKEN).body()).contains("\"read\":21", "\"created\":9");

    assertThat(names("category=VILLAGE")).contains("Lô Lô Chải").doesNotContain("[TEST] Thị trấn Z");
    assertThat(names("category=NATURE")).contains("[TEST] Đỉnh Z", "[TEST] Hồ Z").doesNotContain("[TEST] Sông Z");
    assertThat(names("category=MARKET")).containsExactly("[TEST] Chợ Z");
    assertThat(categories(placeIdOf("node/" + CoverageFixture.MARKET))).containsExactly("ATTRACTION", "MARKET");
    assertThat(categories(placeIdOf("node/" + CoverageFixture.MOTEL))).containsExactly("HOTEL");
    assertThat(get("/api/places?category=village").statusCode()).isEqualTo(400);
  }

  @Test
  void filtersListTenCategoriesWithNewOnesLast() {
    String body = get("/api/places/filters").body();
    List<String> codes = JsonPath.read(body, "$.categories[*].code");
    List<String> labels = JsonPath.read(body, "$.categories[*].label");
    assertThat(codes).hasSize(10);
    assertThat(codes.subList(7, 10)).containsExactly("NATURE", "MARKET", "VILLAGE");
    assertThat(labels.subList(7, 10)).containsExactly("Thiên nhiên", "Chợ", "Làng bản");
  }

  @Test
  void reIngestUpdatesOsmCategoriesButKeepsSeedCategories() {
    ingestDaNang();
    String motel = placeIdOf("node/" + CoverageFixture.MOTEL);
    // Giả lập Place nạp trước lát này: danh mục cũ, nguồn OSM.
    jdbc.update("delete from place_category_links where place_id = ?::uuid", motel);
    jdbc.update("insert into place_category_links (place_id, category) values (?::uuid, 'ATTRACTION')", motel);
    String seed = seed("0014");
    List<String> seedBefore = categories(seed);

    ingestDaNang();

    assertThat(categories(motel)).containsExactly("HOTEL");
    assertThat(categories(seed)).isEqualTo(seedBefore);
  }
}
