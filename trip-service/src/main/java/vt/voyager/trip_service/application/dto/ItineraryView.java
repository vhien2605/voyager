package vt.voyager.trip_service.application.dto;

import java.time.LocalDate;
import java.util.List;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.value.ItineraryWarning;
import vt.voyager.trip_service.domain.value.TravelLeg;

/** Lịch trình như người xem thấy: các ngày 1…N, nhóm Unscheduled và số tổng (03-design). */
public record ItineraryView(
    long revision,
    List<Day> days,
    List<Item> unscheduled,
    int activityCount,
    long travelSeconds,
    long travelMeters) {

  public record Day(
      int index, LocalDate date, List<Item> activities, List<TravelLeg> legs, int warningCount) {}

  public record Item(Activity activity, List<ItineraryWarning> warnings) {}
}
