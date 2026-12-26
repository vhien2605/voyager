package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * V8: mọi Province có relation ranh giới OSM (admin_level=4, tra Overpass ngày 2026-12-26), nên
 * job nạp nhận được cả 34 Province, không chỉ Đà Nẵng.
 */
class ProvinceBoundaryMigrationIntegrationTest extends ApiTestSupport {

  private Map<String, Long> relations() {
    return jdbc.queryForList("select code, osm_relation_id from provinces").stream()
        .collect(
            Collectors.toMap(
                r -> (String) r.get("code"),
                r -> r.get("osm_relation_id") == null ? 0L : ((Number) r.get("osm_relation_id")).longValue()));
  }

  @Test
  void everyProvinceHasADistinctBoundaryRelation() {
    Map<String, Long> relations = relations();
    assertThat(relations).hasSize(34);
    assertThat(relations.values()).allMatch(id -> id > 0).doesNotHaveDuplicates();
  }

  @Test
  void knownRelationsMatchOsm() {
    assertThat(relations())
        .containsEntry("DA_NANG", 1891418L)
        .containsEntry("HA_NOI", 1903516L)
        // Hà Giang cũ nằm trong Tuyên Quang mới: điểm 22.8233,104.9836 thuộc relation này.
        .containsEntry("TUYEN_QUANG", 1903418L)
        .containsEntry("HO_CHI_MINH", 1973756L)
        .containsEntry("LANG_SON", 5522596L);
  }
}
