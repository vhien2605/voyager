package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.value.DayHours;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.OpeningPeriod;

/** TC-002: bất biến của OpeningPeriod và weekView (RULE-18, FR-006). */
class OpeningPeriodTest {

  static final LocalTime EIGHT = LocalTime.of(8, 0);

  static Stream<Arguments> invalidPeriods() {
    return Stream.of(
        Arguments.of("allDay kèm giờ mở", 1, EIGHT, null, true),
        Arguments.of("allDay kèm giờ đóng", 1, null, EIGHT, true),
        Arguments.of("không phải allDay mà thiếu giờ đóng", 1, EIGHT, null, false),
        Arguments.of("không phải allDay mà thiếu giờ mở", 1, null, EIGHT, false),
        Arguments.of("giờ mở bằng giờ đóng", 1, EIGHT, EIGHT, false),
        Arguments.of("ngày 0", 0, EIGHT, LocalTime.of(9, 0), false),
        Arguments.of("ngày 8", 8, null, null, true));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidPeriods")
  void rejectsInvalidShapes(String label, int day, LocalTime opens, LocalTime closes, boolean allDay) {
    assertThatThrownBy(() -> new OpeningPeriod(day, opens, closes, allDay))
        .isInstanceOf(InvalidPlaceInputException.class)
        .extracting(e -> ((InvalidPlaceInputException) e).code())
        .isEqualTo("INVALID_OPENING_PERIOD");
  }

  @Test
  void acceptsOvernightAndAllDayPeriods() {
    var overnight = OpeningPeriod.of(6, "18:00", "02:00");
    assertThat(overnight.closes()).isBefore(overnight.opens());
    assertThat(OpeningPeriod.allDay(7).allDay()).isTrue();
  }

  @Test
  void weekViewOfP6HasSevenDaysWithTwoMondayPeriodsInOrder() {
    var p6 =
        new OpeningHours(
            List.of(OpeningPeriod.of(1, "13:00", "17:00"), OpeningPeriod.of(1, "07:00", "11:00")));

    List<DayHours> week = p6.weekView();

    assertThat(p6.known()).isTrue();
    assertThat(week).extracting(DayHours::dayOfWeek).containsExactly(1, 2, 3, 4, 5, 6, 7);
    assertThat(week.getFirst().periods())
        .containsExactly(OpeningPeriod.of(1, "07:00", "11:00"), OpeningPeriod.of(1, "13:00", "17:00"));
    assertThat(week.subList(1, 7)).allSatisfy(day -> assertThat(day.periods()).isEmpty());
  }

  @Test
  void allDayComesBeforeTimedPeriodsOnTheSameDay() {
    var hours = new OpeningHours(List.of(OpeningPeriod.of(6, "18:00", "02:00"), OpeningPeriod.allDay(6)));

    assertThat(hours.weekView().get(5).periods().getFirst().allDay()).isTrue();
  }

  @Test
  void p3WithoutPeriodsIsUnknownNotClosed() {
    var p3 = new OpeningHours(List.of());

    assertThat(p3.known()).isFalse();
    assertThat(p3.weekView()).isEmpty();
  }
}
