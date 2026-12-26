package vt.voyager.place_service.domain;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import vt.voyager.place_service.domain.value.OpeningPeriod;

/**
 * Bộ ca dùng chung của R-A3 (06-testcases.md): P1–P6 và các thời điểm của EC-004…EC-007. TC-001
 * chạy bộ này trên domain, TC-008 chạy trên SQL; hai bên phải cho cùng một tập Place mở.
 */
public final class OpeningHoursCases {
  private OpeningHoursCases() {}

  /** Tuần 2026-12-26 (thứ 7) đến 2026-12-28 (thứ 2), giờ Asia/Ho_Chi_Minh. */
  static final LocalDateTime SAT = LocalDateTime.of(2026, 12, 26, 0, 0);

  static final LocalDateTime SUN = SAT.plusDays(1);
  static final LocalDateTime MON = SAT.plusDays(2);

  public static Map<String, List<OpeningPeriod>> places() {
    var places = new LinkedHashMap<String, List<OpeningPeriod>>();
    places.put("P1", List.of(OpeningPeriod.of(6, "18:00", "02:00")));
    var everyDay = new ArrayList<OpeningPeriod>();
    for (int day = 1; day <= 7; day++) {
      everyDay.add(OpeningPeriod.of(day, "07:00", "17:00"));
    }
    places.put("P2", everyDay);
    places.put("P3", List.of());
    places.put("P4", List.of(OpeningPeriod.allDay(6)));
    places.put("P5", List.of(OpeningPeriod.of(7, "20:00", "01:00")));
    places.put(
        "P6", List.of(OpeningPeriod.of(1, "07:00", "11:00"), OpeningPeriod.of(1, "13:00", "17:00")));
    return places;
  }

  /** Thời điểm → tập Place mở, đúng bảng của TC-001. */
  public static Map<LocalDateTime, Set<String>> moments() {
    var moments = new LinkedHashMap<LocalDateTime, Set<String>>();
    moments.put(SAT.withHour(23).withMinute(30), Set.of("P1", "P4"));
    moments.put(SAT.withHour(23).withMinute(59), Set.of("P1", "P4"));
    moments.put(SUN, Set.of("P1"));
    moments.put(SUN.withHour(1).withMinute(59), Set.of("P1"));
    moments.put(SUN.withHour(2), Set.of());
    moments.put(SAT.withHour(7), Set.of("P2", "P4"));
    moments.put(SAT.withHour(17), Set.of("P4"));
    moments.put(MON.withMinute(30), Set.of("P5"));
    moments.put(MON.withHour(12), Set.of("P2"));
    moments.put(MON.withHour(14), Set.of("P2", "P6"));
    return moments;
  }
}
