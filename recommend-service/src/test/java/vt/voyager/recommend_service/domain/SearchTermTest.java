package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.recommend_service.domain.exception.InvalidFieldException;
import vt.voyager.recommend_service.domain.value.FoldedText;
import vt.voyager.recommend_service.domain.value.SearchTerm;

class SearchTermTest {
  @Test
  void foldingIgnoresCaseAccentsAndTheStrokeOfD() {
    assertThat(FoldedText.of("Đường PHỞ Huế").value()).isEqualTo("duong pho hue");
    assertThat(FoldedText.of("a\u0302\u0301").value()).isEqualTo("a");
  }

  @Test
  void theTermIsStrippedThenFolded() {
    assertThat(SearchTerm.of("  Đà ").folded().value()).isEqualTo("da");
    assertThat(SearchTerm.of("a".repeat(100)).folded().value()).hasSize(100);
    // 100 điểm mã ngoài BMP vẫn là 100 ký tự.
    assertThat(SearchTerm.of("😀".repeat(100)).length()).isEqualTo(100);
    assertThat(SearchTerm.of("😀😀").length()).isEqualTo(2);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "   ", "a", "😀", "a\u0301", "ab\u0000", "ab\ud800"})
  void aTermThatCannotBeSearchedIsRefused(String q) {
    assertThatThrownBy(() -> SearchTerm.of(q))
        .isInstanceOf(InvalidFieldException.class)
        .extracting("field")
        .isEqualTo("query");
  }

  @Test
  void aTermOverAHundredCharactersIsRefused() {
    assertThatThrownBy(() -> SearchTerm.of("a".repeat(101)))
        .isInstanceOf(InvalidFieldException.class);
  }
}
