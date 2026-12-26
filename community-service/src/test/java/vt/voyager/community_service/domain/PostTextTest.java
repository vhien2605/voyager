package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.PostText;

/** TC-001: giới hạn chữ của bài. */
class PostTextTest {

  private static void refused(String text, boolean withOtherContent) {
    assertThatThrownBy(() -> PostText.bodyOf(text, withOtherContent))
        .isInstanceOfSatisfying(
            InvalidFieldException.class,
            e -> {
              assertThat(e.getField()).isEqualTo("text");
              assertThat(e.getMessage()).isEqualTo("Giá trị không hợp lệ: text");
            });
  }

  @Test
  void oneToFiveThousandCodePointsAreKeptAsTyped() {
    for (var text :
        new String[] {
          "a", "a".repeat(5000), "😀".repeat(5000), "  <script>alert(1)</script>\n"
        }) {
      assertThat(PostText.bodyOf(text, false)).isEqualTo(text);
      assertThat(PostText.bodyOf(text, true)).isEqualTo(text);
    }
  }

  @Test
  void tooLongNulAndHalfSurrogatesAreAlwaysRefused() {
    for (var text :
        new String[] {"a".repeat(5001), "😀".repeat(5001), "a\u0000b", "a\uD83D", "\uDE00a"}) {
      refused(text, false);
      refused(text, true);
    }
  }

  @Test
  void blankNeedsOtherContent() {
    for (var text : new String[] {null, "", "   \n", "\u200B\u200D\uFEFF", "\u3164"}) {
      refused(text, false);
      assertThat(PostText.bodyOf(text, true)).isEmpty();
    }
  }
}
