package vt.voyager.trip_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.RouteSource;

/** TC-013, RULE-21: vòng tròn lớn × 1,4; 35 km/h; làm tròn lên phút. */
class EstimatedRoutePlannerTest {
  private final EstimatedRoutePlanner planner = new EstimatedRoutePlanner(1.4, 35);

  @Test
  void estimatesFromTheGreatCircle() {
    var from = new Coordinates(21.0, 105.0);
    var to = new Coordinates(21.0, 105.1);
    // Oracle độc lập: haversine, R = 6 371 008,8 m → 10 381 m.
    double phi = Math.toRadians(21.0);
    double dLambda = Math.toRadians(0.1);
    double h = Math.pow(Math.cos(phi) * Math.sin(dLambda / 2), 2);
    double meters = 2 * 6_371_008.8 * Math.asin(Math.sqrt(h));
    assertThat(Math.round(meters)).isEqualTo(10381);

    var route = planner.route(from, to);
    assertThat(route.distanceMeters()).isEqualTo(14533);
    assertThat(route.durationSeconds()).isEqualTo(1500);
    assertThat(route.source()).isEqualTo(RouteSource.ESTIMATE);
    assertThat(route.geometry()).isEqualTo(Polyline6.encode(from, to));
  }

  @Test
  void wholeMinutesStayWhole() {
    // 14 000 m / 35 km/h = 24 phút đúng.
    assertThat(EstimatedRoutePlanner.seconds(14000, 35)).isEqualTo(1440);
    assertThat(EstimatedRoutePlanner.seconds(14001, 35)).isEqualTo(1500);
    assertThat(EstimatedRoutePlanner.seconds(0, 35)).isZero();
  }

  @Test
  void encodesPolyline6() {
    // Ví dụ của thuật toán polyline (độ chính xác 5) nhân 10 ở toạ độ: kiểm bằng giải mã ngược.
    var a = new Coordinates(38.5, -120.2);
    var b = new Coordinates(40.7, -120.95);
    assertThat(Polyline6.decode(Polyline6.encode(a, b))).containsExactly(a, b);
    assertThat(Polyline6.encode(new Coordinates(0, 0), new Coordinates(0, 0))).isEqualTo("????");
  }
}
