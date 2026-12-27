package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.adapter.ApiTestSupport;

/**
 * ADR-030 của trip-core: mọi Province (34, theo mã hành chính) và mọi Destination, kể cả tỉnh chưa
 * có Place nào; khác {@code /filters} chỉ trả tỉnh đã có Place.
 */
class PlaceRegionsIntegrationTest extends ApiTestSupport {

  @Test
  void regionsListEveryProvinceAndDestination() {
    var response = get("/api/places/regions");
    assertThat(response.statusCode()).isEqualTo(200);
    String body = response.body();

    List<String> codes = JsonPath.read(body, "$.provinces[*].code");
    assertThat(codes).hasSize(34).doesNotHaveDuplicates().contains("DA_NANG", "TUYEN_QUANG");
    // Mã hành chính 01 (Hà Nội) đứng đầu.
    assertThat(codes.getFirst()).isEqualTo("HA_NOI");
    // Tên ngắn, không có "Tỉnh"/"Thành phố" (TC-002 bước 1).
    assertThat(JsonPath.<List<String>>read(body, "$.provinces[?(@.code=='DA_NANG')].name"))
        .containsExactly("Đà Nẵng");
    assertThat(JsonPath.<List<String>>read(body, "$.provinces[?(@.code=='TUYEN_QUANG')].name"))
        .containsExactly("Tuyên Quang");

    List<Map<String, String>> hoiAn = JsonPath.read(body, "$.destinations[?(@.code=='HOI_AN')]");
    assertThat(hoiAn).hasSize(1);
    assertThat(hoiAn.getFirst())
        .containsEntry("name", "Hội An")
        .containsEntry("provinceCode", "DA_NANG");
  }

  @Test
  void regionsAreReadOnly() {
    assertThat(send("POST", "/api/places/regions").statusCode()).isEqualTo(405);
  }
}
