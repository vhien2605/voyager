package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.value.OsmRef;
import vt.voyager.place_service.domain.value.PlaceIdV5;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;

/** TC-026: ODbL Export (FR-013, RULE-05, ADR-013). */
class OdblExportIntegrationTest extends IngestTestSupport {
  private final JsonMapper json = JsonMapper.builder().build();

  private List<JsonNode> lines(String body) {
    return body.lines().filter(l -> !l.isBlank()).map(json::readTree).toList();
  }

  @Test
  void tc026a_withOnlyTheSeedTheExportIsJustTheLicenceHeader() {
    var response = get("/internal/odbl-export", TOKEN);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/x-ndjson");
    String today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).format(DateTimeFormatter.BASIC_ISO_DATE);
    assertThat(response.headers().firstValue("Content-Disposition").orElseThrow())
        .isEqualTo("attachment; filename=\"voyager-osm-odbl-" + today + ".ndjson\"");
    List<JsonNode> lines = lines(response.body());
    assertThat(lines).hasSize(1);
    JsonNode header = lines.getFirst();
    assertThat(header.path("license").asString()).isEqualTo("ODbL-1.0");
    assertThat(header.path("licenseUrl").asString()).isEqualTo("https://opendatacommons.org/licenses/odbl/1-0/");
    assertThat(header.path("attribution").asString()).isEqualTo("© OpenStreetMap contributors");
    assertThat(header.path("generatedAt").asString()).isNotBlank();
  }

  @Test
  void tc026b_afterIngestOnlyOsmFieldsAreExported() {
    ingestDaNang();
    // Seed 0002 có trường nguồn WIKIDATA nhưng không có trường nguồn OSM.
    jdbc.update(
        "insert into place_field_sources (place_id, field, source) values (?::uuid, 'DESCRIPTION', 'WIKIDATA')",
        seed("0002"));

    List<JsonNode> lines = lines(get("/internal/odbl-export", TOKEN).body());
    Map<String, JsonNode> byPlace =
        lines.stream().skip(1).collect(Collectors.toMap(l -> l.path("placeId").asString(), l -> l));

    assertThat(lines.getFirst().path("license").asString()).isEqualTo("ODbL-1.0");
    // 4 CREATED + 2 MERGED (0014, 0017). Seed 0106 (Cầu Rồng) đã đủ mọi trường mà OSM có, nên
    // không có trường nguồn OSM và không có dòng (FR-013).
    assertThat(byPlace).hasSize(6).doesNotContainKey(seed("0106"));
    for (JsonNode line : byPlace.values()) {
      assertThat(line.path("osmRef").asString()).matches("(node|way|relation)/[0-9]+");
      assertThat(line.path("fields").has("description")).isFalse();
    }
    assertThat(byPlace).doesNotContainKey(seed("0002"));

    JsonNode banhMi = byPlace.get(seed("0014"));
    assertThat(banhMi.path("osmRef").asString()).isEqualTo("node/" + DanangMiniFixture.BANH_MI_PHUONG);
    // Seed 0014 thiếu toạ độ và giờ mở cửa, nên nhận hai trường đó từ OSM (như TC-027); tên và
    // mô tả seed không bao giờ được xuất.
    assertThat(banhMi.path("fields").propertyNames()).containsExactlyInAnyOrder("coordinates", "openingHours");
    assertThat(banhMi.path("fields").path("coordinates").path("lat").isNumber()).isTrue();

    String quanMot = PlaceIdV5.of(OsmRef.parse("node/" + DanangMiniFixture.QUAN_MOT)).toString();
    JsonNode created = byPlace.get(quanMot).path("fields");
    assertThat(created.path("name").asString()).isEqualTo("[TEST] Quán Một");
    assertThat(created.path("website").asString()).startsWith("https://");
    assertThat(created.path("categories").isArray()).isTrue();
    assertThat(created.path("coordinates").has("lon")).isTrue();
    assertThat(created.path("openingHours").isArray()).isTrue();
    assertThat(created.path("openingHours").size()).isPositive();
  }

  @Test
  void tc026_withoutTheTokenIs401() {
    assertThat(get("/internal/odbl-export").statusCode()).isEqualTo(401);
  }
}
