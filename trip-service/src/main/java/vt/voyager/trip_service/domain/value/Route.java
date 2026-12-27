package vt.voyager.trip_service.domain.value;

/** Đường đi giữa hai toạ độ; {@code geometry} là polyline6, có thể null. */
public record Route(int durationSeconds, int distanceMeters, String geometry, RouteSource source) {
  public static Route none() {
    return new Route(0, 0, null, RouteSource.ESTIMATE);
  }
}
