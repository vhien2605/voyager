package vt.voyager.trip_service.domain.service;

import java.util.ArrayList;
import java.util.List;
import vt.voyager.trip_service.domain.aggregate.Activity;
import vt.voyager.trip_service.domain.port.RoutePlanner;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;
import vt.voyager.trip_service.domain.value.TravelLeg;

/**
 * FR-012: ghép cặp Place Activity liên tiếp của một ngày theo {@code position}, bỏ qua việc tự do và
 * Place không có toạ độ. Hai điểm cách nhau dưới 10 m thì đoạn bằng 0, không hỏi {@link
 * RoutePlanner}.
 */
public final class TravelLegs {
  private TravelLegs() {}

  public static List<TravelLeg> of(List<Activity> day, RoutePlanner planner) {
    var legs = new ArrayList<TravelLeg>();
    Activity previous = null;
    for (Activity a : day) {
      if (coordinates(a) == null) {
        continue;
      }
      if (previous != null) {
        var route = between(coordinates(previous), coordinates(a), planner);
        legs.add(
            new TravelLeg(
                previous.id(),
                a.id(),
                route.durationSeconds(),
                route.distanceMeters(),
                route.geometry(),
                route.source()));
      }
      previous = a;
    }
    return legs;
  }

  public static Route between(Coordinates from, Coordinates to, RoutePlanner planner) {
    return from.near(to) ? Route.none() : planner.route(from, to);
  }

  /** Toạ độ của một Place Activity; null với việc tự do hoặc Place thiếu toạ độ. */
  public static Coordinates coordinates(Activity a) {
    if (a.kind() != ActivityKind.PLACE || !a.place().hasPosition()) {
      return null;
    }
    return new Coordinates(a.place().latitude(), a.place().longitude());
  }
}
