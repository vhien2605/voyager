package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.value.DestinationCode;
import vt.voyager.place_service.domain.value.ProvinceCode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** RULE-10…RULE-15, US-001 tiêu chí 3, EC-008: chuẩn hoá từ khoá, kiểm bộ lọc và trang. */
class PlaceSearchCriteriaTest {

  static PlaceSearchCriteria parse(String q, String page, String size) {
    return PlaceSearchCriteria.parse(q, null, null, null, null, null, page, size);
  }

  static PlaceSearchCriteria filters(List<String> category, List<String> area, List<String> openNow) {
    return PlaceSearchCriteria.parse(null, category, null, null, area, openNow, null, null);
  }

  static void assertInvalidFilter(List<String> category, List<String> area, List<String> openNow) {
    assertThatThrownBy(() -> filters(category, area, openNow))
        .as("category=%s area=%s openNow=%s", category, area, openNow)
        .isInstanceOfSatisfying(
            InvalidPlaceInputException.class, e -> assertThat(e.code()).isEqualTo("INVALID_FILTER"));
  }

  @Test
  void noFiltersMeansEverything() {
    var criteria = filters(null, null, null);
    assertThat(criteria.categories()).isEmpty();
    assertThat(criteria.province()).isNull();
    assertThat(criteria.destination()).isNull();
    assertThat(criteria.openNow()).isFalse();
  }

  @Test
  void categoriesAreExactCodesAndRepeatsCountOnce() {
    var criteria = filters(List.of("CAFE", "CAFE", "BEACH"), null, null);
    assertThat(criteria.categories()).containsExactlyInAnyOrder(PlaceCategory.CAFE, PlaceCategory.BEACH);
    assertInvalidFilter(List.of("culture"), null, null);
    assertInvalidFilter(List.of(""), null, null);
    assertInvalidFilter(List.of("CAFE", "XYZ"), null, null);
  }

  @Test
  void areaIsOneExactLegacyCodeAndMapsToTheNewFilters() {
    // place-ingest FR-003: HOI_AN ≡ destination, DA_NANG ≡ province (nay gồm cả Hội An).
    var hoiAn = filters(null, List.of("HOI_AN"), null);
    assertThat(hoiAn.destination()).isEqualTo(new DestinationCode("HOI_AN"));
    assertThat(hoiAn.province()).isNull();
    var daNang = filters(null, List.of("DA_NANG"), null);
    assertThat(daNang.province()).isEqualTo(new ProvinceCode("DA_NANG"));
    assertThat(daNang.destination()).isNull();
    assertInvalidFilter(null, List.of("HUE"), null);
    assertInvalidFilter(null, List.of("hoi_an"), null);
    assertInvalidFilter(null, List.of(""), null);
    assertInvalidFilter(null, List.of("DA_NANG", "HOI_AN"), null);
  }

  @Test
  void openNowIsOneLiteralBoolean() {
    assertThat(filters(null, null, List.of("true")).openNow()).isTrue();
    assertThat(filters(null, null, List.of("false")).openNow()).isFalse();
    assertInvalidFilter(null, null, List.of("yes"));
    assertInvalidFilter(null, null, List.of("1"));
    assertInvalidFilter(null, null, List.of("TRUE"));
    assertInvalidFilter(null, null, List.of("true", "false"));
  }

  @Test
  void keywordIsTrimmedAndIgnoredBelowTwoCharacters() {
    assertThat(parse("  hội an  ", null, null).query()).isEqualTo("hội an");
    assertThat(parse(" a ", null, null).query()).isNull();
    assertThat(parse("   ", null, null).query()).isNull();
    assertThat(parse(null, null, null).query()).isNull();
    assertThat(parse("ab", null, null).query()).isEqualTo("ab");
  }

  @Test
  void keywordLongerThanOneHundredCharactersIsRejected() {
    assertThat(parse("a".repeat(100), null, null).query()).hasSize(100);
    // Giới hạn tính sau khi cắt khoảng trắng.
    assertThat(parse(" " + "a".repeat(100) + " ", null, null).query())
        .hasSize(100);
    assertThatThrownBy(() -> parse("a".repeat(101), null, null))
        .isInstanceOfSatisfying(
            InvalidPlaceInputException.class, e -> assertThat(e.code()).isEqualTo("INVALID_QUERY"));
  }

  @Test
  void pageAndSizeDefaultToZeroAndTwenty() {
    var criteria = parse(null, null, null);
    assertThat(criteria.page()).isZero();
    assertThat(criteria.size()).isEqualTo(20);
    assertThat(criteria.offset()).isZero();
  }

  @Test
  void pageAndSizeBoundsAreAccepted() {
    var criteria = parse(null, "3", "50");
    assertThat(criteria.page()).isEqualTo(3);
    assertThat(criteria.size()).isEqualTo(50);
    assertThat(criteria.offset()).isEqualTo(150);
    assertThat(parse(null, "0", "1").size()).isEqualTo(1);
  }

  @Test
  void pageOrSizeOutOfRangeOrNotANumberIsRejected() {
    String[][] bad = {{"-1", null}, {null, "0"}, {null, "51"}, {null, "abc"}, {"x", null}, {"", null}};
    for (String[] pair : bad) {
      assertThatThrownBy(() -> parse(null, pair[0], pair[1]))
          .as("page=%s size=%s", pair[0], pair[1])
          .isInstanceOfSatisfying(
              InvalidPlaceInputException.class, e -> assertThat(e.code()).isEqualTo("INVALID_PAGE"));
    }
  }

  static PlaceSearchCriteria regions(List<String> province, List<String> destination, List<String> area) {
    return PlaceSearchCriteria.parse(null, null, province, destination, area, null, null, null);
  }

  @Test
  void provinceAndDestinationAreSingleWellFormedCodes() {
    var criteria = regions(List.of("HA_NOI"), List.of("HOI_AN"), null);
    assertThat(criteria.province()).isEqualTo(new ProvinceCode("HA_NOI"));
    assertThat(criteria.destination()).isEqualTo(new DestinationCode("HOI_AN"));
    for (var bad :
        List.of(
            List.of("da_nang"), List.of(""), List.of("X"), List.of("DA-NANG"),
            List.of("A" + "B".repeat(30)), List.of("DA_NANG", "DA_NANG"))) {
      assertThatThrownBy(() -> regions(bad, null, null))
          .as("province=%s", bad)
          .isInstanceOfSatisfying(
              InvalidPlaceInputException.class, e -> assertThat(e.code()).isEqualTo("INVALID_FILTER"));
      assertThatThrownBy(() -> regions(null, bad, null))
          .as("destination=%s", bad)
          .isInstanceOf(InvalidPlaceInputException.class);
    }
    assertThat(regions(List.of("A" + "B".repeat(29)), null, null).province()).isNotNull();
  }

  @Test
  void legacyAreaCannotBeCombinedWithTheNewFilters() {
    assertThatThrownBy(() -> regions(List.of("DA_NANG"), null, List.of("DA_NANG")))
        .isInstanceOf(InvalidPlaceInputException.class);
    assertThatThrownBy(() -> regions(null, List.of("HOI_AN"), List.of("HOI_AN")))
        .isInstanceOf(InvalidPlaceInputException.class);
  }
}
