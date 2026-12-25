package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/** RULE-10, RULE-14, US-001 tiêu chí 3: chuẩn hoá từ khoá và kiểm trang. */
class PlaceSearchCriteriaTest {

  @Test
  void keywordIsTrimmedAndIgnoredBelowTwoCharacters() {
    assertThat(PlaceSearchCriteria.parse("  hội an  ", null, null).query()).isEqualTo("hội an");
    assertThat(PlaceSearchCriteria.parse(" a ", null, null).query()).isNull();
    assertThat(PlaceSearchCriteria.parse("   ", null, null).query()).isNull();
    assertThat(PlaceSearchCriteria.parse(null, null, null).query()).isNull();
    assertThat(PlaceSearchCriteria.parse("ab", null, null).query()).isEqualTo("ab");
  }

  @Test
  void keywordLongerThanOneHundredCharactersIsRejected() {
    assertThat(PlaceSearchCriteria.parse("a".repeat(100), null, null).query()).hasSize(100);
    // Giới hạn tính sau khi cắt khoảng trắng.
    assertThat(PlaceSearchCriteria.parse(" " + "a".repeat(100) + " ", null, null).query())
        .hasSize(100);
    assertThatThrownBy(() -> PlaceSearchCriteria.parse("a".repeat(101), null, null))
        .isInstanceOfSatisfying(
            InvalidPlaceInputException.class, e -> assertThat(e.code()).isEqualTo("INVALID_QUERY"));
  }

  @Test
  void pageAndSizeDefaultToZeroAndTwenty() {
    var criteria = PlaceSearchCriteria.parse(null, null, null);
    assertThat(criteria.page()).isZero();
    assertThat(criteria.size()).isEqualTo(20);
    assertThat(criteria.offset()).isZero();
  }

  @Test
  void pageAndSizeBoundsAreAccepted() {
    var criteria = PlaceSearchCriteria.parse(null, "3", "50");
    assertThat(criteria.page()).isEqualTo(3);
    assertThat(criteria.size()).isEqualTo(50);
    assertThat(criteria.offset()).isEqualTo(150);
    assertThat(PlaceSearchCriteria.parse(null, "0", "1").size()).isEqualTo(1);
  }

  @Test
  void pageOrSizeOutOfRangeOrNotANumberIsRejected() {
    String[][] bad = {{"-1", null}, {null, "0"}, {null, "51"}, {null, "abc"}, {"x", null}, {"", null}};
    for (String[] pair : bad) {
      assertThatThrownBy(() -> PlaceSearchCriteria.parse(null, pair[0], pair[1]))
          .as("page=%s size=%s", pair[0], pair[1])
          .isInstanceOfSatisfying(
              InvalidPlaceInputException.class, e -> assertThat(e.code()).isEqualTo("INVALID_PAGE"));
    }
  }
}
