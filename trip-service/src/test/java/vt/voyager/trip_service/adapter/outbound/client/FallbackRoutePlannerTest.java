package vt.voyager.trip_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.port.RouteCache;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;
import vt.voyager.trip_service.domain.value.RouteSource;

/** FR-012: không cấu hình OSRM thì chỉ ước tính và không ghi cache. */
class FallbackRoutePlannerTest {
  @Test
  void withoutOsrmOnlyEstimates() {
    var writes = new ArrayList<Route>();
    RouteCache cache =
        new RouteCache() {
          @Override
          public Optional<Route> find(Coordinates from, Coordinates to, Instant notBefore) {
            return Optional.empty();
          }

          @Override
          public void put(Coordinates from, Coordinates to, Route route, Instant fetchedAt) {
            writes.add(route);
          }
        };
    var planner =
        new FallbackRoutePlanner(
            cache,
            null,
            new EstimatedRoutePlanner(1.4, 35),
            Clock.fixed(Instant.parse("2027-03-01T00:00:00Z"), ZoneOffset.UTC));
    var route = planner.route(new Coordinates(21.0, 105.0), new Coordinates(21.0, 105.1));
    assertThat(route.source()).isEqualTo(RouteSource.ESTIMATE);
    assertThat(writes).isEqualTo(List.of());
  }
}
