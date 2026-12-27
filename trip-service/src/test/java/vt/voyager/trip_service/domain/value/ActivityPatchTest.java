package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

class ActivityPatchTest {
  private static final LocalTime NINE = LocalTime.of(9, 0);
  private static final LocalTime TEN = LocalTime.of(10, 0);

  @Test
  void onlyGivenFieldsChange() {
    var empty = ActivityPatch.of(false, null, null, null, null, false, false, null, false, null);
    assertThat(empty.moves()).isFalse();
    assertThat(empty.retime()).isFalse();
    var position = ActivityPatch.of(false, null, 2, null, null, false, false, null, false, null);
    assertThat(position.moves()).isTrue();
    var clear = ActivityPatch.of(false, null, null, null, null, true, true, "  ", true, " Cà phê ");
    assertThat(clear.retime()).isTrue();
    assertThat(clear.note()).isNull();
    assertThat(clear.title()).isEqualTo("Cà phê");
  }

  @Test
  void timesAndTextAreChecked() {
    assertThatThrownBy(() -> ActivityPatch.of(false, null, null, NINE, null, false, false, null, false, null))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> ActivityPatch.of(false, null, null, TEN, NINE, false, false, null, false, null))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> ActivityPatch.of(false, null, null, null, TEN, true, false, null, false, null))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> ActivityPatch.of(false, null, null, null, null, false, false, null, true, ""))
        .isInstanceOf(InvalidInputException.class);
  }
}
