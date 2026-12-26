package vt.voyager.messaging_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.value.MessageText;

class MessageTextTest {

  @Test
  void keepsWhatWasTyped() {
    for (var text :
        List.of("a", "  a \n", "x".repeat(2000), "😀".repeat(2000), "👨\u200D👩\u200D👧", "é", "!", "a\u200B")) {
      assertThat(new MessageText(text).value()).isEqualTo(text);
    }
  }

  /** Java 25 chưa biết Unicode 17: điểm mã chưa gán vẫn là thứ người dùng nhìn thấy. */
  @Test
  void acceptsCharactersNewerThanTheRuntime() {
    for (var text :
        List.of(
            Character.toString(0x1FAEA), Character.toString(0x3FFFD), "e\u0301")) {
      assertThat(new MessageText(text).value()).isEqualTo(text);
    }
  }

  @Test
  void refusesCodePointsThatDrawNothingWhenAlone() {
    for (var text :
        List.of(
            "\u0301",
            "\u2800",
            Character.toString(0xE0100),
            "\u2065",
            "\uE000",
            "\uFFF0",
            "\uFFF8",
            Character.toString(0xE0000),
            Character.toString(0xE0FFF))) {
      assertThatThrownBy(() -> new MessageText(text))
          .as(Integer.toHexString(text.codePointAt(0)))
          .isInstanceOf(InvalidFieldException.class);
    }
  }

  @Test
  void refusesEmptyInvisibleTooLongAndBrokenText() {
    var texts =
        new String[] {
          null,
          "",
          " \n\t",
          "\u200B\u200D\uFEFF",
          "\u3164\u2800",
          "\u0301",
          "x".repeat(2001),
          "😀".repeat(2001),
          "a" + (char) 0,
          "a" + (char) 0xD800,
          (char) 0xDC00 + "a",
          "a" + (char) 0xDC00 + (char) 0xD800
        };
    for (var text : texts) {
      assertThatThrownBy(() -> new MessageText(text))
          .isInstanceOf(InvalidFieldException.class)
          .hasMessageContaining("text")
          .hasMessageNotContaining("xxx");
    }
  }
}
