package vt.voyager.trip_service.domain.port;

import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;

/** Thời gian và đường đi giữa hai toạ độ (ADR-031). Luôn trả một Route: OSRM hoặc ước tính. */
public interface RoutePlanner {
  Route route(Coordinates from, Coordinates to);
}
