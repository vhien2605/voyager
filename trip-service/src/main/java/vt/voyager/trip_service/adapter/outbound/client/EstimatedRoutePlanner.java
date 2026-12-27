package vt.voyager.trip_service.adapter.outbound.client;

import vt.voyager.trip_service.domain.port.RoutePlanner;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;
import vt.voyager.trip_service.domain.value.RouteSource;

/**
 * Ước tính khi không có OSRM (RULE-21): quãng đường = vòng tròn lớn × {@code factor}; thời gian =
 * quãng đường / {@code speedKmh}, làm tròn lên phút; đường là đoạn thẳng.
 */
public class EstimatedRoutePlanner implements RoutePlanner {
  private final double factor;
  private final double speedKmh;

  public EstimatedRoutePlanner(double factor, double speedKmh) {
    this.factor = factor;
    this.speedKmh = speedKmh;
  }

  @Override
  public Route route(Coordinates from, Coordinates to) {
    int meters = (int) Math.round(from.distanceMeters(to) * factor);
    return new Route(
        seconds(meters, speedKmh), meters, Polyline6.encode(from, to), RouteSource.ESTIMATE);
  }

  static int seconds(int meters, double speedKmh) {
    // Trừ một sai số nhỏ để phép chia đúng (14 000 m / 35 km/h = 24 phút) không bị làm tròn lên.
    double minutes = meters * 60.0 / (speedKmh * 1000);
    return (int) Math.ceil(minutes - 1e-9) * 60;
  }
}
