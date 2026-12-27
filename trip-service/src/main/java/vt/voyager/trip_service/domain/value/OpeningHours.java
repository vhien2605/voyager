package vt.voyager.trip_service.domain.value;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Giờ mở cửa trong Place Snapshot, theo giờ Việt Nam (GLOSSARY "Opening Hours"). Khoảng có giờ
 * đóng ≤ giờ mở là qua nửa đêm. {@code known=false} nghĩa là chưa có thông tin, không phải đóng
 * cửa.
 */
public record OpeningHours(boolean known, List<Day> days) {
  private static final int DAY = 24 * 60;

  public OpeningHours {
    days = days == null ? List.of() : List.copyOf(days);
  }

  public static OpeningHours unknown() {
    return new OpeningHours(false, List.of());
  }

  /** {@code dayOfWeek} 1 = thứ Hai … 7 = Chủ nhật (ISO). */
  public record Day(int dayOfWeek, List<Period> periods) {
    public Day {
      periods = periods == null ? List.of() : List.copyOf(periods);
    }
  }

  public record Period(LocalTime opens, LocalTime closes, boolean allDay) {
    /** [mở, đóng) theo phút tính từ 00:00 của ngày đó; qua nửa đêm thì đóng > 1440. */
    int[] minutes() {
      if (allDay) {
        return new int[] {0, DAY};
      }
      int open = opens.toSecondOfDay() / 60;
      int close = closes.toSecondOfDay() / 60;
      return new int[] {open, close <= open ? close + DAY : close};
    }

    String text() {
      return allDay ? "Cả ngày" : opens + "–" + closes;
    }
  }

  private List<Period> periodsOf(DayOfWeek dow) {
    return days.stream()
        .filter(d -> d.dayOfWeek() == dow.getValue())
        .flatMap(d -> d.periods().stream())
        .toList();
  }

  /**
   * Khoảng {@code [start, end)} của ngày {@code date} nằm trọn trong một khoảng mở, kể cả khoảng qua
   * nửa đêm của ngày hôm trước (GLOSSARY "Open Now"). Không biết giờ thì coi là mở.
   */
  public boolean covers(LocalDate date, LocalTime start, LocalTime end) {
    if (!known) {
      return true;
    }
    int from = start.toSecondOfDay() / 60;
    int to = end.toSecondOfDay() / 60;
    var windows = new ArrayList<int[]>();
    for (Period p : periodsOf(date.getDayOfWeek())) {
      windows.add(p.minutes());
    }
    for (Period p : periodsOf(date.minusDays(1).getDayOfWeek())) {
      int[] m = p.minutes();
      if (m[1] > DAY) {
        windows.add(new int[] {m[0] - DAY, m[1] - DAY});
      }
    }
    return windows.stream().anyMatch(w -> w[0] <= from && to <= w[1]);
  }

  /** Giờ mở của ngày, ví dụ "07:00–17:00"; không có khoảng nào thì "Nghỉ". */
  public String textFor(LocalDate date) {
    var periods = periodsOf(date.getDayOfWeek());
    return periods.isEmpty()
        ? "Nghỉ"
        : periods.stream().map(Period::text).collect(Collectors.joining(", "));
  }
}
