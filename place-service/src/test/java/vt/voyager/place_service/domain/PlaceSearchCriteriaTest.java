package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** RULE-10…RULE-15, US-001 tiêu chí 3, EC-008: chuẩn hoá từ khoá, kiểm bộ lọc và trang. */
class PlaceSearchCriteriaTest {

  static PlaceSearchCriteria parse(String q, String page, String size) {
    return PlaceSearchCriteria.parse(q, null, null, null, page, size);
  }

  static PlaceSearchCriteria filters(List<String> category, List<String> area, List<String> openNow) {
    return PlaceSearchCriteria.parse(null, category, area, openNow, null, null);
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
    assertThat(criteria.area()).isNull();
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
  void areaIsOneExactCode() {
    assertThat(filters(null, List.of("HOI_AN"), null).area()).isEqualTo(Area.HOI_AN);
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
}
