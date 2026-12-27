package vt.voyager.trip_service.domain.value;

/** Toạ độ WGS84 của một Place. */
public record Coordinates(double latitude, double longitude) {
  private static final double EARTH_RADIUS_M = 6_371_008.8;
  /** ADR-031: hai Place cách nhau dưới 10 m coi như cùng chỗ. */
  public static final double SAME_SPOT_M = 10;

  /** Khoảng cách vòng tròn lớn (haversine), mét. */
  public double distanceMeters(Coordinates other) {
    double phi1 = Math.toRadians(latitude);
    double phi2 = Math.toRadians(other.latitude);
    double dPhi = phi2 - phi1;
    double dLambda = Math.toRadians(other.longitude - longitude);
    double h =
        Math.pow(Math.sin(dPhi / 2), 2)
            + Math.cos(phi1) * Math.cos(phi2) * Math.pow(Math.sin(dLambda / 2), 2);
    return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
  }

  public boolean near(Coordinates other) {
    return distanceMeters(other) < SAME_SPOT_M;
  }
}
