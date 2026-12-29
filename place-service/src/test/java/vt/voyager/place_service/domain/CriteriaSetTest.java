package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.place_service.domain.value.Criterion.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-001: bảng D3, D4 viết tay. */
class CriteriaSetTest {

  @Test
  void moiLoaiDiaDiemCoDungBo() {
    var hotel = List.of(LOCATION, ROOM, SERVICE, VALUE);
    var dining = List.of(LOCATION, FOOD, STAFF, SPACE, VALUE);
    var sight = List.of(LOCATION, SCENERY, SERVICE, VALUE, UNCROWDED);
    var outdoor = List.of(LOCATION, SCENERY, CLEANLINESS, SAFETY, UNCROWDED);
    var market = List.of(LOCATION, GOODS, CLEANLINESS, VALUE, ATMOSPHERE);
    var expected =
        Map.of(
            PlaceCategory.HOTEL, hotel,
            PlaceCategory.RESTAURANT, dining,
            PlaceCategory.CAFE, dining,
            PlaceCategory.ATTRACTION, sight,
            PlaceCategory.CULTURE, sight,
            PlaceCategory.ENTERTAINMENT, sight,
            PlaceCategory.VILLAGE, sight,
            PlaceCategory.BEACH, outdoor,
            PlaceCategory.NATURE, outdoor,
            PlaceCategory.MARKET, market);
    assertThat(expected).hasSize(PlaceCategory.values().length);
    expected.forEach(
        (category, criteria) ->
            assertThat(CriteriaSet.of(List.of(category)).criteria()).isEqualTo(criteria));
  }

  @Test
  void nhieuLoaiThiLayBoDungTruocTrongThuTuUuTien() {
    assertThat(set(PlaceCategory.CAFE, PlaceCategory.HOTEL)).isEqualTo(CriteriaSet.HOTEL);
    assertThat(set(PlaceCategory.MARKET, PlaceCategory.RESTAURANT)).isEqualTo(CriteriaSet.DINING);
    assertThat(set(PlaceCategory.BEACH, PlaceCategory.MARKET)).isEqualTo(CriteriaSet.MARKET);
    assertThat(set(PlaceCategory.ATTRACTION, PlaceCategory.BEACH)).isEqualTo(CriteriaSet.OUTDOOR);
    assertThat(set(PlaceCategory.ATTRACTION, PlaceCategory.CULTURE)).isEqualTo(CriteriaSet.SIGHT);
  }

  @Test
  void mucLaSoNguyenPhanHaiMuoi() {
    assertThat(scores(CriteriaSet.HOTEL, 5, 4, 4, 5).level()).isEqualTo(90);
    assertThat(scores(CriteriaSet.HOTEL, 3, 3, 4, 4).level()).isEqualTo(70);
    assertThat(scores(CriteriaSet.DINING, 5, 4, 4, 4, 4).level()).isEqualTo(84);
    assertThat(scores(CriteriaSet.DINING, 1, 1, 1, 1, 1).level()).isEqualTo(20);
    assertThat(scores(CriteriaSet.HOTEL, 5, 5, 5, 5).level()).isEqualTo(100);
  }

  @Test
  void thieuThuaSaiSaoHoacKhongPhaiSoNguyenThiTuChoi() {
    var ok = Map.<String, Object>of("LOCATION", 5, "ROOM", 4, "SERVICE", 4, "VALUE", 5);
    CriterionScores.of(CriteriaSet.HOTEL, ok);
    for (Map<String, Object> bad :
        List.of(
            Map.<String, Object>of("LOCATION", 5, "ROOM", 4, "SERVICE", 4),
            Map.<String, Object>of("LOCATION", 5, "ROOM", 4, "SERVICE", 4, "FOOD", 5),
            Map.<String, Object>of("LOCATION", 5, "ROOM", 4, "SERVICE", 4, "VALUE", 5, "FOOD", 1),
            Map.<String, Object>of("LOCATION", 0, "ROOM", 4, "SERVICE", 4, "VALUE", 5),
            Map.<String, Object>of("LOCATION", 6, "ROOM", 4, "SERVICE", 4, "VALUE", 5),
            Map.<String, Object>of("LOCATION", 4.5, "ROOM", 4, "SERVICE", 4, "VALUE", 5),
            Map.<String, Object>of("LOCATION", "5", "ROOM", 4, "SERVICE", 4, "VALUE", 5))) {
      assertThatThrownBy(() -> CriterionScores.of(CriteriaSet.HOTEL, bad))
          .isInstanceOfSatisfying(
              InvalidReviewException.class, e -> assertThat(e.field()).isEqualTo("scores"));
    }
    assertThatThrownBy(() -> CriterionScores.of(CriteriaSet.HOTEL, null))
        .isInstanceOf(InvalidReviewException.class);
  }

  private static CriteriaSet set(PlaceCategory... categories) {
    return CriteriaSet.of(List.of(categories));
  }

  static CriterionScores scores(CriteriaSet set, int... stars) {
    var map = new java.util.LinkedHashMap<String, Object>();
    for (int i = 0; i < stars.length; i++) {
      map.put(set.criteria().get(i).name(), stars[i]);
    }
    return CriterionScores.of(set, map);
  }
}
