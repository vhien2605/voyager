package vt.voyager.place_service.domain.value;

/**
 * Hình chữ nhật quanh toạ độ của Place cho Text Search (ADR-022, RULE-16): ±0,0015° vĩ độ (khoảng
 * 167 m), kinh độ chia thêm cho {@code cos(vĩ độ)} để hai cạnh gần bằng nhau.
 */
public record SearchArea(double lowLatitude, double lowLongitude, double highLatitude, double highLongitude) {
  public static final double HALF_SIDE_DEGREES = 0.0015;

  public static SearchArea around(Coordinates c) {
    double dLon = HALF_SIDE_DEGREES / Math.cos(Math.toRadians(c.latitude()));
    return new SearchArea(
        c.latitude() - HALF_SIDE_DEGREES,
        c.longitude() - dLon,
        c.latitude() + HALF_SIDE_DEGREES,
        c.longitude() + dLon);
  }
}
