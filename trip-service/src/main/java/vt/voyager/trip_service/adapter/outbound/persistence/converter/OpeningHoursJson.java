package vt.voyager.trip_service.adapter.outbound.persistence.converter;

import java.time.LocalTime;
import java.util.List;
import vt.voyager.trip_service.domain.value.OpeningHours;

/**
 * Opening Hours dạng JSON có giờ "HH:mm", cùng hình với {@code openingHours} của place-service; dùng
 * cho cột {@code place_opening} và cho lời gọi place-service.
 */
public record OpeningHoursJson(boolean known, List<DayJson> days) {
  public record DayJson(int dayOfWeek, List<PeriodJson> periods) {}

  public record PeriodJson(String opens, String closes, boolean allDay) {}

  public static OpeningHoursJson of(OpeningHours hours) {
    return new OpeningHoursJson(
        hours.known(),
        hours.days().stream()
            .map(
                d ->
                    new DayJson(
                        d.dayOfWeek(),
                        d.periods().stream()
                            .map(
                                p ->
                                    new PeriodJson(
                                        text(p.opens()), text(p.closes()), p.allDay()))
                            .toList()))
            .toList());
  }

  public OpeningHours toDomain() {
    if (days == null) {
      return new OpeningHours(known, List.of());
    }
    return new OpeningHours(
        known,
        days.stream()
            .map(
                d ->
                    new OpeningHours.Day(
                        d.dayOfWeek(),
                        d.periods() == null
                            ? List.of()
                            : d.periods().stream()
                                .map(
                                    p ->
                                        new OpeningHours.Period(
                                            time(p.opens()), time(p.closes()), p.allDay()))
                                .toList()))
            .toList());
  }

  private static String text(LocalTime time) {
    return time == null ? null : time.toString();
  }

  private static LocalTime time(String text) {
    return text == null ? null : LocalTime.parse(text);
  }
}
