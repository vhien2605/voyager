package vt.voyager.trip_service.adapter.outbound.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.web.client.RestClientException;
import vt.voyager.trip_service.domain.port.RouteCache;
import vt.voyager.trip_service.domain.port.RoutePlanner;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;

/**
 * FR-012, RULE-21: cache còn hạn → OSRM (nếu có cấu hình và circuit đóng) → ước tính. Chỉ cache kết
 * quả OSRM. Lỗi mạng hoặc timeout mở circuit 60 giây.
 */
public class FallbackRoutePlanner implements RoutePlanner {
  static final Duration CACHE_TTL = Duration.ofDays(30);
  static final Duration CIRCUIT = Duration.ofSeconds(60);

  private final RouteCache cache;
  /** Null khi {@code voyager.routing.osrm-url} rỗng: chỉ ước tính. */
  private final OsrmRoutePlanner osrm;
  private final EstimatedRoutePlanner estimate;
  private final Clock clock;
  private volatile Instant openUntil = Instant.MIN;

  public FallbackRoutePlanner(
      RouteCache cache, OsrmRoutePlanner osrm, EstimatedRoutePlanner estimate, Clock clock) {
    this.cache = cache;
    this.osrm = osrm;
    this.estimate = estimate;
    this.clock = clock;
  }

  @Override
  public Route route(Coordinates from, Coordinates to) {
    Instant now = clock.instant();
    var cached = cache.find(from, to, now.minus(CACHE_TTL));
    if (cached.isPresent()) {
      return cached.get();
    }
    if (osrm != null && !now.isBefore(openUntil)) {
      try {
        var found = osrm.route(from, to);
        if (found.isPresent()) {
          cache.put(from, to, found.get(), now);
          return found.get();
        }
      } catch (RestClientException e) {
        openUntil = now.plus(CIRCUIT);
      }
    }
    return estimate.route(from, to);
  }

  /** Đóng circuit ngay; dùng khi khởi động lại phép thử. */
  public void closeCircuit() {
    openUntil = Instant.MIN;
  }
}
