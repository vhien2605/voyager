package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.OpeningHoursParser;
import vt.voyager.place_service.domain.value.OpeningPeriod;

/** TC-006: phần con của cú pháp opening_hours (ADR-017, EC-007); ngày 1 = thứ Hai. */
class OpeningHoursParserTest {

  private static Map<Integer, List<String>> week(String raw) {
    OpeningHours hours = OpeningHoursParser.parse(raw).orElseThrow();
    return hours.periods().stream()
        .collect(
            Collectors.groupingBy(
                OpeningPeriod::dayOfWeek,
                TreeMap::new,
                Collectors.mapping(
                    p -> p.allDay() ? "allDay" : p.opens() + "-" + p.closes(), Collectors.toList())));
  }

  @Test
  void twentyFourSeven() {
    var w = week("24/7");
    assertThat(w).hasSize(7);
    assertThat(w.values()).allSatisfy(v -> assertThat(v).containsExactly("allDay"));
  }

  @Test
  void weekdaysOnly() {
    assertThat(week("Mo-Fr 08:00-17:00"))
        .containsOnlyKeys(1, 2, 3, 4, 5)
        .allSatisfy((d, v) -> assertThat(v).containsExactly("08:00-17:00"));
  }

  @Test
  void dayListWithTwoRanges() {
    assertThat(week("Sa,Su 09:00-12:00,14:00-18:00"))
        .containsOnlyKeys(6, 7)
        .allSatisfy((d, v) -> assertThat(v).containsExactly("09:00-12:00", "14:00-18:00"));
  }

  @Test
  void overnightRange() {
    assertThat(week("Fr-Sa 18:00-02:00"))
        .containsOnlyKeys(5, 6)
        .allSatisfy((d, v) -> assertThat(v).containsExactly("18:00-02:00"));
  }

  @Test
  void laterRuleReplacesTheDaysItNames() {
    assertThat(week("Mo-Fr 08:00-17:00; We off")).containsOnlyKeys(1, 2, 4, 5);
  }

  @Test
  void noDaysMeansEveryDayAndTwentyFourHundredIsMidnight() {
    assertThat(week("08:00-22:00")).hasSize(7);
    var midnight = OpeningHoursParser.parse("10:00-24:00").orElseThrow().periods();
    assertThat(midnight).hasSize(7).allSatisfy(p -> assertThat(p.closes()).isEqualTo(LocalTime.MIDNIGHT));
  }

  @Test
  void wrappingDayRangeCoversTheWeekend() {
    assertThat(week("Sa-Mo 10:00-12:00")).containsOnlyKeys(6, 7, 1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Mo-Fr 08:00-17:00; PH off",
        "sunrise-sunset",
        "Jan-Mar Mo 10:00-12:00",
        "Mo 10:00-10:00",
        "Mo 25:00-26:00",
        "Mo 10:00-24:30",
        "Mo-Fr 08:00-17:00;",
        "Mo-Fr 8:00-17:00",
        "Mo-Xx 08:00-17:00"
      })
  void anythingElseIsUnparsed(String raw) {
    assertThat(OpeningHoursParser.parse(raw)).isEmpty();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   "})
  void blankIsUnknown(String raw) {
    assertThat(OpeningHoursParser.parse(raw)).isEmpty();
  }
}
