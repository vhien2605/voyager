package vt.voyager.trip_service.domain.port;

import java.time.Instant;
import java.util.Optional;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;

/** Cache kết quả OSRM theo cặp toạ độ làm tròn 5 chữ số (RULE-21). */
public interface RouteCache {
  /** Bản lấy về từ {@code notBefore} trở đi; cũ hơn thì như không có. */
  Optional<Route> find(Coordinates from, Coordinates to, Instant notBefore);

  /** Ghi hoặc thay bản của cặp này. */
  void put(Coordinates from, Coordinates to, Route route, Instant fetchedAt);
}
