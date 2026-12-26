package vt.voyager.messaging_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.value.SearchTerm;

class SearchTermTest {

  @Test
  void blanksAtBothEndsDoNotCountAndTheLimitsAreInCodePoints() {
    assertThat(SearchTerm.of("  na \n").value()).isEqualTo("na");
    assertThat(SearchTerm.of("a".repeat(100)).value()).hasSize(100);
    assertThat(SearchTerm.of("😀".repeat(100)).value()).hasSize(200);
    assertThat(SearchTerm.of("%_").value()).isEqualTo("%_");
    for (var wrong :
        new String[] {
          null,
          "",
          "đ",
          " a ",
          "%",
          "é",
          "e\u0301",
          "a".repeat(101),
          "a\u0000b",
          "a\uD800"
        }) {
      assertThatThrownBy(() -> SearchTerm.of(wrong))
          .as(wrong)
          .isInstanceOfSatisfying(
              InvalidFieldException.class, e -> assertThat(e.getField()).isEqualTo("q"))
          .hasMessageNotContaining("aaa");
    }
  }

  @Test
  void caseAndVietnameseMarksAreIgnoredAnywhereInAWord() {
    var term = SearchTerm.of("ĐÀ NẴ");

    assertThat(term.matches("Mai đi Đà Nẵng")).isTrue();
    assertThat(term.matches("mai di da nang")).isTrue();
    assertThat(term.matches("Đa\u0300 Na\u0306\u0303ng")).isTrue();
    assertThat(term.matches("Đà Lạt")).isFalse();
    assertThat(term.matches(null)).isFalse();
  }

  @Test
  void theSnippetOfAShortTextIsTheWholeText() {
    var text = "x".repeat(150) + " Đà Nẵng";

    assertThat(SearchTerm.of("da nang").snippet(text)).isEqualTo(text);
  }

  @Test
  void theSnippetOfALongTextIsCutAroundTheFirstMatch() {
    var term = SearchTerm.of("da nang");
    // Emoji trước chỗ trùng: vị trí phải tính theo điểm mã, không theo char.
    var middle = "😀".repeat(300) + "Đà Nẵng" + "y".repeat(300) + "Đà Nẵng";

    var snippet = term.snippet(middle);

    assertThat(snippet.codePointCount(0, snippet.length())).isEqualTo(160);
    assertThat(snippet).startsWith("…😀").endsWith("y…").contains("😀Đà Nẵngy");

    var start = term.snippet("Đà Nẵng" + "y".repeat(300));
    assertThat(start).hasSize(160).startsWith("Đà Nẵng").endsWith("y…");

    var end = term.snippet("y".repeat(300) + "Đà Nẵng");
    assertThat(end).hasSize(160).startsWith("…y").endsWith("Đà Nẵng");
  }

  @Test
  void aMatchThatJavaCanNotFindGivesTheBeginning() {
    var snippet = SearchTerm.of("zz").snippet("a".repeat(400));

    assertThat(snippet).isEqualTo("a".repeat(159) + "…");
  }
}
