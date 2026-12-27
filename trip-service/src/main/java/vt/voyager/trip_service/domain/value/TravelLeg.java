package vt.voyager.trip_service.domain.value;

import java.util.UUID;

/** Đoạn di chuyển giữa hai Place Activity liên tiếp trong một ngày (FR-012). */
public record TravelLeg(
    UUID fromActivityId,
    UUID toActivityId,
    int durationSeconds,
    int distanceMeters,
    String geometry,
    RouteSource source) {

  /** Phút cần đi, làm tròn lên. */
  public int minutes() {
    return (durationSeconds + 59) / 60;
  }
}
