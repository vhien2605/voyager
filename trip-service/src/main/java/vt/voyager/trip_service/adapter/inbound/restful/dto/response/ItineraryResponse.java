package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** {@code ItineraryView} của 03-design. */
public record ItineraryResponse(
    long revision, List<DayResponse> days, List<ActivityResponse> unscheduled, Summary summary) {
  public record Summary(int activityCount, long travelSeconds, long travelMeters) {}
}
