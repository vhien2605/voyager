package vt.voyager.trip_service.domain.aggregate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.NotFoundException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.FieldError;

/** TC-009 (luật của nhóm), TC-010 ({@code move}), TC-004 bước 1–3 ({@code shrinkTo}). */
class ItineraryTest {
  private static LocalTime t(String hhmm) {
    return LocalTime.parse(hhmm);
  }

  private final Itinerary itinerary = Itinerary.restore(UUID.randomUUID(), List.of());

  private Activity task(String title, Integer day, String start, String end) {
    return itinerary.add(
        UUID.randomUUID(),
        ActivityKind.CUSTOM,
        title,
        null,
        day,
        start == null ? null : t(start),
        end == null ? null : t(end),
        null,
        3);
  }

  private List<String> titles(Integer day) {
    return itinerary.group(day).stream().map(Activity::title).toList();
  }

  private List<Integer> positions(Integer day) {
    return itinerary.group(day).stream().map(Activity::position).toList();
  }

  private static String code(Throwable e) {
    return ((RuleViolationException) e).code();
  }

  @Test
  void addsAtTheEndOfItsGroup() {
    task("A", 1, "08:00", "09:00");
    task("B", 1, null, null);
    task("U", null, null, null);
    assertThat(titles(1)).containsExactly("A", "B");
    assertThat(positions(1)).containsExactly(0, 1);
    assertThat(titles(null)).containsExactly("U");
    assertThat(itinerary.size()).isEqualTo(3);
  }

  @Test
  void dayMustBeInsideTheTrip() {
    for (int day : new int[] {0, 4}) {
      assertThatThrownBy(() -> task("X", day, null, null))
          .satisfies(e -> assertThat(code(e)).isEqualTo("DAY_OUT_OF_RANGE"));
    }
    assertThatThrownBy(
            () ->
                itinerary.add(
                    UUID.randomUUID(), ActivityKind.CUSTOM, "X", null, 1, null, null, null, 0))
        .satisfies(e -> assertThat(code(e)).isEqualTo("DAY_OUT_OF_RANGE"));
    assertThat(itinerary.size()).isZero();
  }

  @Test
  void atMostThreeHundredActivities() {
    var many = new ArrayList<Activity>();
    for (int i = 0; i < Itinerary.MAX_ACTIVITIES; i++) {
      many.add(
          Activity.restore(UUID.randomUUID(), ActivityKind.CUSTOM, "x", null, null, i, null, null, null));
    }
    var full = Itinerary.restore(UUID.randomUUID(), many);
    assertThatThrownBy(
            () -> full.add(UUID.randomUUID(), ActivityKind.CUSTOM, "y", null, null, null, null, null, 3))
        .satisfies(e -> assertThat(code(e)).isEqualTo("LIMIT_EXCEEDED"));
  }

  @Test
  void timesAreCheckedTogether() {
    var a = task("A", 1, "08:00", "09:00");
    itinerary.retime(a.id(), t("09:00"), t("10:00"));
    assertThat(a.startTime()).isEqualTo(t("09:00"));
    itinerary.retime(a.id(), null, null);
    assertThat(a.startTime()).isNull();
    assertThat(a.endTime()).isNull();
    var u = task("U", null, null, null);
    assertThatThrownBy(() -> itinerary.retime(u.id(), t("09:00"), t("10:00")))
        .isInstanceOfSatisfying(
            InvalidInputException.class,
            e -> assertThat(e.errors()).containsExactly(new FieldError("startTime", "REQUIRES_DAY")));
  }

  @Test
  void checkTimesReportsEveryProblem() {
    var errors = new ArrayList<FieldError>();
    Itinerary.checkTimes(1, t("09:00"), null, errors);
    Itinerary.checkTimes(1, t("09:00"), t("09:00"), errors);
    Itinerary.checkTimes(null, t("09:00"), t("10:00"), errors);
    Itinerary.checkTimes(1, null, null, errors);
    assertThat(errors)
        .containsExactly(
            new FieldError("endTime", "REQUIRED_TOGETHER"),
            new FieldError("endTime", "NOT_AFTER_START"),
            new FieldError("startTime", "REQUIRES_DAY"));
  }

  @Test
  void movesInsideAGroup() {
    task("A", 1, null, null);
    task("B", 1, null, null);
    var c = task("C", 1, null, null);
    itinerary.move(c.id(), 1, 0, 3, null);
    assertThat(titles(1)).containsExactly("C", "A", "B");
    assertThat(positions(1)).containsExactly(0, 1, 2);
    itinerary.move(c.id(), 1, 0, 3, null);
    assertThat(titles(1)).containsExactly("C", "A", "B");
    itinerary.move(c.id(), 1, 99, 3, null);
    assertThat(titles(1)).containsExactly("A", "B", "C");
  }

  @Test
  void movesToAnotherDayKeepingTimes() {
    task("A", 1, null, null);
    var b = task("B", 1, "10:00", "11:00");
    task("D", 2, null, null);
    itinerary.move(b.id(), 2, 0, 3, null);
    assertThat(titles(1)).containsExactly("A");
    assertThat(titles(2)).containsExactly("B", "D");
    assertThat(positions(2)).containsExactly(0, 1);
    assertThat(b.startTime()).isEqualTo(t("10:00"));
    // Không gửi position: đặt cuối nhóm mới.
    itinerary.move(b.id(), 3, null, 3, null);
    assertThat(titles(3)).containsExactly("B");
    assertThat(titles(2)).containsExactly("D");
  }

  @Test
  void unscheduledDropsTimesAndScheduledTakesTheDefault() {
    var a = task("A", 1, "08:00", "09:00");
    itinerary.move(a.id(), null, 0, 3, null);
    assertThat(a.dayIndex()).isNull();
    assertThat(a.startTime()).isNull();
    itinerary.move(a.id(), 2, null, 3, new vt.voyager.trip_service.domain.value.TimeSlot(t("08:00"), t("09:00")));
    assertThat(a.dayIndex()).isEqualTo(2);
    assertThat(a.startTime()).isEqualTo(t("08:00"));
  }

  @Test
  void moveChecksTheTargetAndThePosition() {
    var a = task("A", 1, null, null);
    assertThatThrownBy(() -> itinerary.move(a.id(), 4, 0, 3, null))
        .satisfies(e -> assertThat(code(e)).isEqualTo("DAY_OUT_OF_RANGE"));
    assertThatThrownBy(() -> itinerary.move(a.id(), 1, -1, 3, null))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> itinerary.move(UUID.randomUUID(), 1, 0, 3, null))
        .isInstanceOfSatisfying(
            NotFoundException.class, e -> assertThat(e.code()).isEqualTo("ACTIVITY_NOT_FOUND"));
  }

  @Test
  void removeRenumbersTheGroup() {
    task("A", 1, null, null);
    var b = task("B", 1, null, null);
    task("C", 1, null, null);
    var removed = itinerary.remove(b.id());
    assertThat(removed.title()).isEqualTo("B");
    assertThat(titles(1)).containsExactly("A", "C");
    assertThat(positions(1)).containsExactly(0, 1);
  }

  @Test
  void shrinkingMovesLateDaysToTheEndOfUnscheduledInOrder() {
    var x = task("X", 1, "08:00", "09:00");
    task("W", null, null, null);
    var y = task("Y", 3, "08:00", "09:00");
    task("Z", 3, "10:00", "11:00");

    assertThat(itinerary.shrinkTo(2)).isEqualTo(2);
    assertThat(titles(null)).containsExactly("W", "Y", "Z");
    assertThat(positions(null)).containsExactly(0, 1, 2);
    assertThat(y.startTime()).isNull();
    assertThat(titles(1)).containsExactly("X");
    assertThat(x.startTime()).isEqualTo(t("08:00"));

    assertThat(itinerary.shrinkTo(0)).isEqualTo(1);
    assertThat(titles(null)).containsExactly("W", "Y", "Z", "X");
    assertThat(itinerary.shrinkTo(5)).isZero();
  }

  @Test
  void lastTimedEndOfADay() {
    assertThat(itinerary.lastTimed(1)).isEmpty();
    task("A", 1, "08:00", "09:30");
    task("B", 1, null, null);
    task("C", 1, "07:00", "07:30");
    assertThat(itinerary.lastTimed(1)).get().extracting(Activity::title).isEqualTo("A");
  }
}
