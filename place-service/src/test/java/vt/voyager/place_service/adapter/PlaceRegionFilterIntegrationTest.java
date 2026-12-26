package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * place-ingest TC-001, TC-002, TC-003: lọc theo Province/Destination, alias {@code area}, vùng
 * trong item và chi tiết. Kỳ vọng lấy từ seed (Hội An 20, Đà Nẵng 18) và FR-001…FR-003.
 */
class PlaceRegionFilterIntegrationTest extends ApiTestSupport {

  static final String OLD_TOWN = "3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0001";
  static final String DRAGON_BRIDGE = "3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0106";

  private long total(String query) {
    var response = get("/api/places?size=50&" + query);
    assertThat(response.statusCode()).as(query).isEqualTo(200);
    return JsonPath.<Integer>read(response.body(), "$.total");
  }

  private List<String> ids(String query) {
    return JsonPath.read(get("/api/places?size=50&" + query).body(), "$.items[*].id");
  }

  @Test
  void provinceAndDestinationFilterTheSeed() {
    assertThat(total("province=DA_NANG")).isEqualTo(38);
    assertThat(total("destination=HOI_AN")).isEqualTo(20);
    assertThat(
            JsonPath.<List<String>>read(
                get("/api/places?size=50&destination=HOI_AN").body(), "$.items[*].destination.code"))
        .hasSize(20)
        .containsOnly("HOI_AN");
    assertThat(total("province=DA_NANG&destination=HOI_AN")).isEqualTo(20);
    assertThat(total("province=HA_NOI")).isZero();
  }

  @Test
  void legacyAreaIsAnAlias() {
    assertThat(ids("area=HOI_AN")).containsExactlyInAnyOrderElementsOf(ids("destination=HOI_AN"));
    assertThat(total("area=DA_NANG")).isEqualTo(38);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "province=XYZ",
        "province=da_nang",
        "province=DA_NANG&province=DA_NANG",
        "province=HA_NOI&destination=HOI_AN",
        "area=HOI_AN&destination=HOI_AN",
        "area=DA_NANG&province=DA_NANG",
        "area=QUANG_NAM",
        "destination=NOWHERE"
      })
  void invalidRegionFiltersAreRejected(String query) {
    var response = get("/api/places?" + query);
    assertThat(response.statusCode()).as(query).isEqualTo(400);
    assertThat((String) JsonPath.read(response.body(), "$.code")).isEqualTo("INVALID_FILTER");
  }

  @Test
  void filtersListProvincesWithPlacesAndTheirDestinations() {
    String body = get("/api/places/filters").body();
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.provinces"))
        .containsExactly(Map.of("code", "DA_NANG", "label", "Thành phố Đà Nẵng"));
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.destinations"))
        .containsExactly(Map.of("code", "HOI_AN", "label", "Hội An", "province", "DA_NANG"));
    assertThat(JsonPath.<List<String>>read(body, "$.areas[*].code"))
        .containsExactly("DA_NANG", "HOI_AN");
  }

  @Test
  void itemsAndDetailCarryTheRegion() {
    String list = get("/api/places?q=pho%20co").body();
    int index = JsonPath.<List<String>>read(list, "$.items[*].id").indexOf(OLD_TOWN);
    assertThat(index).isNotNegative();
    String item = "$.items[" + index + "]";
    assertThat((String) JsonPath.read(list, item + ".area")).isEqualTo("HOI_AN");
    assertThat((String) JsonPath.read(list, item + ".province.code")).isEqualTo("DA_NANG");
    assertThat((String) JsonPath.read(list, item + ".province.label"))
        .isEqualTo("Thành phố Đà Nẵng");
    assertThat((String) JsonPath.read(list, item + ".destination.code")).isEqualTo("HOI_AN");

    String oldTown = get("/api/places/" + OLD_TOWN).body();
    assertThat((String) JsonPath.read(oldTown, "$.area")).isEqualTo("HOI_AN");
    assertThat((String) JsonPath.read(oldTown, "$.province.code")).isEqualTo("DA_NANG");
    assertThat((String) JsonPath.read(oldTown, "$.destination.label")).isEqualTo("Hội An");

    String bridge = get("/api/places/" + DRAGON_BRIDGE).body();
    assertThat((String) JsonPath.read(bridge, "$.area")).isEqualTo("DA_NANG");
    assertThat((Object) JsonPath.read(bridge, "$.destination")).isNull();
    assertThat(bridge).doesNotContain("references").doesNotContain("externalId");
  }

  @Test
  void seedHasTheNewRegionColumns() {
    assertThat(
            jdbc.queryForObject(
                "select count(*) from places where province_code = 'DA_NANG'", Integer.class))
        .isGreaterThanOrEqualTo(38);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from places where destination_code = 'HOI_AN'", Integer.class))
        .isGreaterThanOrEqualTo(20);
    assertThat(jdbc.queryForObject("select count(*) from provinces", Integer.class)).isEqualTo(34);
    assertThat(
            jdbc.queryForObject(
                "select osm_relation_id from provinces where code = 'DA_NANG'", Long.class))
        .isEqualTo(1891418L);
  }
}
