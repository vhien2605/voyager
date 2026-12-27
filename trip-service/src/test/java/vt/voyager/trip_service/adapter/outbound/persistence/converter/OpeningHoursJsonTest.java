package vt.voyager.trip_service.adapter.outbound.persistence.converter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.value.OpeningHours;

class OpeningHoursJsonTest {

  @Test
  void roundTripKeepsAllDayAndPastMidnight() {
    var hours =
        new OpeningHours(
            true,
            List.of(
                new OpeningHours.Day(
                    6,
                    List.of(
                        new OpeningHours.Period(LocalTime.of(18, 0), LocalTime.of(2, 0), false))),
                new OpeningHours.Day(7, List.of(new OpeningHours.Period(null, null, true)))));
    var json = OpeningHoursJson.of(hours);
    assertThat(json.days().get(0).periods().get(0).opens()).isEqualTo("18:00");
    assertThat(json.days().get(1).periods().get(0).opens()).isNull();
    assertThat(json.toDomain()).isEqualTo(hours);
  }

  @Test
  void missingListsMeanNothingKnown() {
    assertThat(new OpeningHoursJson(false, null).toDomain()).isEqualTo(OpeningHours.unknown());
    var day = new OpeningHoursJson(true, List.of(new OpeningHoursJson.DayJson(1, null)));
    assertThat(day.toDomain().days().get(0).periods()).isEmpty();
  }
}
