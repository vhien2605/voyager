package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.Hashtags;

/** TC-027 phần luật tách thẻ: bảng chuỗi của EC-011. */
class HashtagsTest {

  private static String decomposed(String text) {
    return Normalizer.normalize(text, Normalizer.Form.NFD);
  }

  /** Cột hai: các thẻ đã bỏ hoa thường và dấu, cách nhau bằng dấu cách. */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      nullValues = "-",
      value = {
        "#a|-",
        "#2026|-",
        "#__|-",
        "#ab|ab",
        "#2a|2a",
        "#_a|_a",
        "#đà_nẵng!|da_nang",
        "#biển#núi|bien",
        "a#biển|-",
        "1#biển|-",
        "_#biển|-",
        "(#biển) #núi|bien nui",
        "##biển|bien",
        "@[1]#biển|bien",
        "#ĐÀNẴNG|danang",
        "#ĐàNẵng #danang #DaNang|danang",
        "#đà nẵng|da",
        "chữ thường|-",
        "# |-",
      })
  void findsTheTagsOfTheTable(String text, String tags) {
    var expected = tags == null ? new String[0] : tags.split(" ");

    assertThat(Hashtags.of(text)).containsExactlyInAnyOrder(expected);
    assertThat(Hashtags.of(decomposed(text))).containsExactlyInAnyOrder(expected);
  }

  @Test
  void aTagIsAtMostFiftyCharactersCountedAfterComposing() {
    assertThat(Hashtags.of("#" + "a".repeat(50))).containsExactly("a".repeat(50));
    assertThat(Hashtags.of("#" + "a".repeat(51))).isEmpty();
    assertThat(Hashtags.of(decomposed("#" + "ẵ".repeat(50)))).containsExactly("a".repeat(50));
    assertThat(Hashtags.of(decomposed("ẵ#biển"))).isEmpty();
  }

  @Test
  void thirtyDifferentTagsAreTheMost() {
    var thirty =
        IntStream.range(0, 30).mapToObj(i -> "#the" + i).collect(Collectors.joining(" "));

    assertThat(Hashtags.of(thirty + " #THE0 #thé1")).hasSize(30);
    assertThatThrownBy(() -> Hashtags.of(thirty + " #nữa"))
        .isInstanceOfSatisfying(
            InvalidFieldException.class, e -> assertThat(e.getField()).isEqualTo("text"));
  }

  @Test
  void theSearchedTagIsFoldedTheSameWay() {
    assertThat(Hashtags.searched("ĐàNẵng")).isEqualTo("danang");
    assertThat(Hashtags.searched(decomposed("ĐàNẵng"))).isEqualTo("danang");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "a", "2026", "#biển", "hai chữ", "biển!", "a#b"})
  void aBrokenSearchedTagIsRefusedWithoutEchoingIt(String tag) {
    assertThatThrownBy(() -> Hashtags.searched(tag))
        .isInstanceOfSatisfying(
            InvalidFieldException.class,
            e -> {
              assertThat(e.getField()).isEqualTo("tag");
              assertThat(e.getMessage()).isEqualTo("Giá trị không hợp lệ: tag");
            });
    assertThatThrownBy(() -> Hashtags.searched(null)).isInstanceOf(InvalidFieldException.class);
  }
}
