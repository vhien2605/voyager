package vt.voyager.trip_service.domain.value;

import java.time.LocalTime;
import java.util.List;
import vt.voyager.trip_service.domain.exception.RuleViolationException;

/**
 * Bản chụp lịch trình của một Itinerary Version (FR-014, ADR-027): điểm đến và mọi Activity kèm
 * Place Snapshot. {@code schemaVersion} cho phép đổi định dạng sau này; bản không đọc được giữ số
 * phiên bản và danh sách rỗng.
 */
public record ItinerarySnapshot(
    int schemaVersion, List<DestinationRef> destinations, List<Entry> activities) {
  public static final int SCHEMA_VERSION = 1;

  /** Một Activity trong bản chụp; {@code dayIndex} null là Unscheduled. */
  public record Entry(
      ActivityKind kind,
      String title,
      PlaceSnapshot place,
      Integer dayIndex,
      int position,
      LocalTime startTime,
      LocalTime endTime,
      String note) {}

  public ItinerarySnapshot {
    destinations = List.copyOf(destinations);
    activities = List.copyOf(activities);
  }

  /** Bản chụp có định dạng mà phiên bản này của trip-service không đọc được. */
  public static ItinerarySnapshot unsupported(int schemaVersion) {
    return new ItinerarySnapshot(schemaVersion, List.of(), List.of());
  }

  /** 409 {@code VERSION_UNSUPPORTED} khi không phải định dạng hiện hành. */
  public void requireSupported() {
    if (schemaVersion != SCHEMA_VERSION) {
      throw RuleViolationException.conflict("VERSION_UNSUPPORTED");
    }
  }

  public int activityCount() {
    return activities.size();
  }
}
