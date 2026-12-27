package vt.voyager.trip_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/** TC-001 (unit): giới hạn của RULE-16, RULE-18, RULE-24. */
class TripDetailsTest {
  private static final LocalDate MAR_1 = LocalDate.parse("2027-03-01");

  private static TripDetails named(String name) {
    return TripDetails.of(name, null, null, null, null, null, null, null);
  }

  private static List<FieldError> errors(Runnable call) {
    try {
      call.run();
    } catch (InvalidInputException e) {
      return e.errors();
    }
    throw new AssertionError("không ném InvalidInputException");
  }

  @Test
  void onlyNameGivesDefaults() {
    var d = named("Hà Giang 3 ngày");
    assertThat(d.name()).isEqualTo("Hà Giang 3 ngày");
    assertThat(d.travelers()).isEqualTo(1);
    assertThat(d.startDate()).isNull();
    assertThat(d.endDate()).isNull();
    assertThat(d.goals()).isEmpty();
    assertThat(d.dayCount()).isZero();
  }

  @Test
  void allFieldsKept() {
    var d =
        TripDetails.of(
            "Hà Giang",
            "Mô tả\nhai dòng",
            MAR_1,
            LocalDate.parse("2027-03-03"),
            4,
            20_000_000L,
            List.of("NATURE", "PHOTOGRAPHY"),
            "săn mây");
    assertThat(d.dayCount()).isEqualTo(3);
    assertThat(d.travelers()).isEqualTo(4);
    assertThat(d.budgetVnd()).isEqualTo(20_000_000L);
    assertThat(d.goals()).isEqualTo(Set.of(TripGoal.NATURE, TripGoal.PHOTOGRAPHY));
    assertThat(d.description()).isEqualTo("Mô tả\nhai dòng");
    assertThat(d.goalNote()).isEqualTo("săn mây");
    assertThat(d.dateOf(3)).isEqualTo(LocalDate.parse("2027-03-03"));
  }

  @Test
  void nameIsTrimmed() {
    assertThat(named("  Đà Lạt  ").name()).isEqualTo("Đà Lạt");
  }

  @Test
  void nameLengthBoundary() {
    assertThat(named("a".repeat(120)).name()).hasSize(120);
    assertThat(errors(() -> named("a".repeat(121)))).containsExactly(new FieldError("name", "SIZE"));
    assertThat(errors(() -> named(""))).containsExactly(new FieldError("name", "SIZE"));
    assertThat(errors(() -> named("   "))).containsExactly(new FieldError("name", "SIZE"));
    assertThat(errors(() -> named(null))).containsExactly(new FieldError("name", "SIZE"));
  }

  @Test
  void controlCharactersRejectedExceptNewlineInDescription() {
    assertThat(errors(() -> named("Đà\u0007Lạt")))
        .containsExactly(new FieldError("name", "CONTROL_CHAR"));
    assertThat(errors(() -> named("Đà\nLạt")))
        .containsExactly(new FieldError("name", "CONTROL_CHAR"));
    assertThat(
            errors(() -> TripDetails.of("ok", "x\u0000", null, null, null, null, null, null)))
        .containsExactly(new FieldError("description", "CONTROL_CHAR"));
    assertThat(
            errors(() -> TripDetails.of("ok", null, null, null, null, null, null, "a\u001bb")))
        .containsExactly(new FieldError("goalNote", "CONTROL_CHAR"));
  }

  @Test
  void textLimits() {
    assertThat(TripDetails.of("ok", "d".repeat(2000), null, null, null, null, null, "g".repeat(500)))
        .isNotNull();
    assertThat(errors(() -> TripDetails.of("ok", "d".repeat(2001), null, null, null, null, null, null)))
        .containsExactly(new FieldError("description", "SIZE"));
    assertThat(errors(() -> TripDetails.of("ok", null, null, null, null, null, null, "g".repeat(501))))
        .containsExactly(new FieldError("goalNote", "SIZE"));
  }

  @Test
  void blankOptionalTextBecomesNull() {
    var d = TripDetails.of("ok", "   ", null, null, null, null, null, "");
    assertThat(d.description()).isNull();
    assertThat(d.goalNote()).isNull();
  }

  @Test
  void datesTogether() {
    assertThat(errors(() -> TripDetails.of("ok", null, MAR_1, null, null, null, null, null)))
        .containsExactly(new FieldError("endDate", "REQUIRED_TOGETHER"));
    assertThat(errors(() -> TripDetails.of("ok", null, null, MAR_1, null, null, null, null)))
        .containsExactly(new FieldError("endDate", "REQUIRED_TOGETHER"));
  }

  @Test
  void endBeforeStart() {
    assertThat(
            errors(
                () ->
                    TripDetails.of(
                        "ok", null, LocalDate.parse("2027-03-03"), MAR_1, null, null, null, null)))
        .containsExactly(new FieldError("endDate", "BEFORE_START"));
  }

  @Test
  void thirtyDaysMax() {
    var thirty =
        TripDetails.of("ok", null, MAR_1, LocalDate.parse("2027-03-30"), null, null, null, null);
    assertThat(thirty.dayCount()).isEqualTo(30);
    assertThat(
            errors(
                () ->
                    TripDetails.of(
                        "ok", null, MAR_1, LocalDate.parse("2027-03-31"), null, null, null, null)))
        .containsExactly(new FieldError("endDate", "TOO_LONG"));
  }

  @Test
  void oneDayTrip() {
    var one = TripDetails.of("ok", null, MAR_1, MAR_1, null, null, null, null);
    assertThat(one.dayCount()).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 51, -3})
  void travelersOutOfRange(int travelers) {
    assertThat(errors(() -> TripDetails.of("ok", null, null, null, travelers, null, null, null)))
        .containsExactly(new FieldError("travelers", "RANGE"));
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 50})
  void travelersInRange(int travelers) {
    assertThat(TripDetails.of("ok", null, null, null, travelers, null, null, null).travelers())
        .isEqualTo(travelers);
  }

  @Test
  void budgetRange() {
    assertThat(TripDetails.of("ok", null, null, null, null, 0L, null, null).budgetVnd()).isZero();
    assertThat(
            TripDetails.of("ok", null, null, null, null, 100_000_000_000L, null, null).budgetVnd())
        .isEqualTo(100_000_000_000L);
    assertThat(errors(() -> TripDetails.of("ok", null, null, null, null, -1L, null, null)))
        .containsExactly(new FieldError("budgetVnd", "RANGE"));
    assertThat(
            errors(() -> TripDetails.of("ok", null, null, null, null, 100_000_000_001L, null, null)))
        .containsExactly(new FieldError("budgetVnd", "RANGE"));
  }

  @Test
  void unknownGoal() {
    assertThat(errors(() -> TripDetails.of("ok", null, null, null, null, null, List.of("SKI"), null)))
        .containsExactly(new FieldError("goals", "UNKNOWN"));
  }

  @Test
  void nullGoalIsUnknown() {
    var goals = new java.util.ArrayList<String>();
    goals.add(null);
    assertThat(errors(() -> TripDetails.of("ok", null, null, null, null, null, goals, null)))
        .containsExactly(new FieldError("goals", "UNKNOWN"));
  }

  @Test
  void tabAndCarriageReturnAllowedInDescriptionOnly() {
    assertThat(TripDetails.of("ok", "a\tb\r\nc", null, null, null, null, null, null).description())
        .isEqualTo("a\tb\r\nc");
    assertThat(errors(() -> named("a\tb"))).containsExactly(new FieldError("name", "CONTROL_CHAR"));
  }

  @Test
  void allErrorsReportedTogether() {
    assertThat(errors(() -> TripDetails.of("", null, MAR_1, null, 0, -1L, List.of("SKI"), null)))
        .containsExactlyInAnyOrder(
            new FieldError("name", "SIZE"),
            new FieldError("endDate", "REQUIRED_TOGETHER"),
            new FieldError("travelers", "RANGE"),
            new FieldError("budgetVnd", "RANGE"),
            new FieldError("goals", "UNKNOWN"));
  }

  @Test
  void dateOfOutsideTripThrows() {
    var d = TripDetails.of("ok", null, MAR_1, MAR_1, null, null, null, null);
    assertThatThrownBy(() -> d.dateOf(2)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> named("x").dateOf(1)).isInstanceOf(IllegalArgumentException.class);
  }
}
