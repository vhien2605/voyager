package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.MessageWindow;

class MessageWindowTest {
  private static final long END = Long.MAX_VALUE;

  @Test
  void turnsEachDirectionIntoARangeOfNumbers() {
    assertThat(MessageWindow.of(null, null, null, null))
        .isEqualTo(new MessageWindow(0, END, true, 50));
    assertThat(MessageWindow.of(10L, null, null, 5)).isEqualTo(new MessageWindow(0, 10, true, 5));
    assertThat(MessageWindow.of(null, 70L, null, null))
        .isEqualTo(new MessageWindow(70, END, false, 50));
    assertThat(MessageWindow.of(null, null, 60L, 10))
        .isEqualTo(new MessageWindow(54, END, false, 10));
    assertThat(MessageWindow.of(null, null, 3L, 50))
        .isEqualTo(new MessageWindow(0, END, false, 50));
    assertThat(MessageWindow.of(null, END, null, 1))
        .isEqualTo(new MessageWindow(END, END, false, 1));
  }

  @Test
  void refusesTwoDirectionsAndValuesOutOfRange() {
    var bad =
        new Long[][] {
          {1L, 1L, null},
          {1L, null, 1L},
          {null, 1L, 1L},
          {0L, null, null},
          {null, -1L, null},
          {null, null, 0L}
        };
    for (var it : bad) {
      assertThatThrownBy(() -> MessageWindow.of(it[0], it[1], it[2], null))
          .isInstanceOf(InvalidFieldException.class);
    }
    for (int size : new int[] {0, 51, -1}) {
      assertThatThrownBy(() -> MessageWindow.of(null, null, null, size))
          .isInstanceOf(InvalidFieldException.class)
          .hasMessageContaining("size");
    }
  }
}
