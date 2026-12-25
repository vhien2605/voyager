package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.adapter.ApiTestSupport;

/** TC-010: mã và nhãn của bộ lọc, đúng thứ tự FR-005. */
class PlaceFiltersIntegrationTest extends ApiTestSupport {

  @Test
  void filtersListEveryCodeWithItsLabelInOrder() {
    var response = get("/api/places/filters");
    assertThat(response.statusCode()).isEqualTo(200);
    String body = response.body();

    assertThat(JsonPath.<List<String>>read(body, "$.categories[*].code"))
        .containsExactly(
            "ATTRACTION", "RESTAURANT", "CAFE", "BEACH", "CULTURE", "ENTERTAINMENT", "HOTEL");
    assertThat(JsonPath.<List<String>>read(body, "$.categories[*].label"))
        .containsExactly(
            "Điểm tham quan", "Nhà hàng", "Cà phê", "Biển", "Văn hoá", "Giải trí", "Khách sạn");
    assertThat(JsonPath.<List<String>>read(body, "$.areas[*].code"))
        .containsExactly("DA_NANG", "HOI_AN");
    assertThat(JsonPath.<List<String>>read(body, "$.areas[*].label"))
        .containsExactly("Đà Nẵng", "Hội An");
  }

  @Test
  void filtersAreReadOnly() {
    assertThat(send("POST", "/api/places/filters").statusCode()).isEqualTo(405);
  }
}
