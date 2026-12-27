package vt.voyager.trip_service.domain.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.ItineraryWarning;
import vt.voyager.trip_service.domain.value.TravelLeg;

/**
 * Hàm thuần tính Itinerary Warning (ADR-032, RULE-11) cho mọi ngày của Trip. Không đổi dữ liệu;
 * Trip chưa có ngày thì không có cảnh báo.
 */
public final class ItineraryAnalyzer {
  private ItineraryAnalyzer() {}

  /** Cảnh báo theo Activity, theo thứ tự OVERLAP, TRAVEL_TIME, MAYBE_CLOSED. */
  public record Result(Map<UUID, List<ItineraryWarning>> warnings, Map<Integer, Integer> counts) {
    public List<ItineraryWarning> warningsOf(UUID activityId) {
      return warnings.getOrDefault(activityId, List.of());
    }

    /** Số Activity của ngày có ít nhất một cảnh báo. */
    public int warningCount(int dayIndex) {
      return counts.getOrDefault(dayIndex, 0);
    }
  }

  public static Result analyze(Itinerary itinerary, LocalDate firstDay, List<TravelLeg> legs) {
    var warnings = new HashMap<UUID, List<ItineraryWarning>>();
    var counts = new HashMap<Integer, Integer>();
    if (firstDay == null) {
      return new Result(warnings, counts);
    }
    var byTarget = new HashMap<UUID, TravelLeg>();
    legs.forEach(leg -> byTarget.put(leg.toActivityId(), leg));
    var days =
        itinerary.activities().stream()
            .map(Activity::dayIndex)
            .filter(d -> d != null)
            .distinct()
            .toList();
    for (int day : days) {
      LocalDate date = firstDay.plusDays(day - 1L);
      var group = itinerary.group(day);
      int flagged = 0;
      for (Activity a : group) {
        var list = new ArrayList<ItineraryWarning>();
        if (a.timed() && overlapsAnother(a, group)) {
          list.add(ItineraryWarning.overlap());
        }
        var leg = byTarget.get(a.id());
        if (leg != null && a.timed()) {
          var from = itinerary.find(leg.fromActivityId());
          if (from.timed()) {
            int gap = (a.startTime().toSecondOfDay() - from.endTime().toSecondOfDay()) / 60;
            if (gap < leg.minutes()) {
              list.add(ItineraryWarning.travelTime(leg.minutes()));
            }
          }
        }
        if (a.timed() && a.kind() == ActivityKind.PLACE) {
          var hours = a.place().openingHours();
          if (!hours.covers(date, a.startTime(), a.endTime())) {
            list.add(ItineraryWarning.maybeClosed(hours.textFor(date)));
          }
        }
        if (!list.isEmpty()) {
          warnings.put(a.id(), List.copyOf(list));
          flagged++;
        }
      }
      counts.put(day, flagged);
    }
    return new Result(warnings, counts);
  }

  private static boolean overlapsAnother(Activity a, List<Activity> group) {
    return group.stream()
        .anyMatch(
            b ->
                b != a
                    && b.timed()
                    && a.startTime().isBefore(b.endTime())
                    && b.startTime().isBefore(a.endTime()));
  }
}
