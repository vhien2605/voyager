package vt.voyager.trip_service.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.value.TimeSlot;

/** RULE-20, TC-009 bước 1–3: giờ mặc định khi thêm Activity vào một ngày. */
class DefaultTimesTest {
  private static LocalTime t(String hhmm) {
    return LocalTime.parse(hhmm);
  }

  @Test
  void emptyDayStartsAtEight() {
    assertThat(DefaultTimes.next(null, 0, 90)).contains(new TimeSlot(t("08:00"), t("09:30")));
    assertThat(DefaultTimes.next(null, 25, null)).contains(new TimeSlot(t("08:00"), t("09:00")));
  }

  @Test
  void followsTheLastTimedActivityPlusTravelRoundedUpToFiveMinutes() {
    // 09:30 + 37 phút = 10:07 → 10:10, thời lượng mặc định 60.
    assertThat(DefaultTimes.next(t("09:30"), 37, null))
        .contains(new TimeSlot(t("10:10"), t("11:10")));
    assertThat(DefaultTimes.next(t("09:30"), 0, 30)).contains(new TimeSlot(t("09:30"), t("10:00")));
    assertThat(DefaultTimes.next(t("09:31"), 0, 30)).contains(new TimeSlot(t("09:35"), t("10:05")));
  }

  @Test
  void noTimeWhenTheDayIsFull() {
    assertThat(DefaultTimes.next(t("23:30"), 0, 60)).isEmpty();
    assertThat(DefaultTimes.next(t("22:59"), 0, 60)).isEmpty();
    assertThat(DefaultTimes.next(t("22:55"), 0, 60)).contains(new TimeSlot(t("22:55"), t("23:55")));
    assertThat(DefaultTimes.next(t("23:58"), 30, 10)).isEmpty();
  }
}
