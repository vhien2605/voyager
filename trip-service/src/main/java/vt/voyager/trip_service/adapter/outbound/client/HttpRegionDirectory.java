package vt.voyager.trip_service.adapter.outbound.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.port.RegionDirectory;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;

/**
 * {@code GET /api/places/regions} của place-service (ADR-030), giữ trong bộ nhớ {@code ttl}. Lỗi
 * khi đã có bản cũ thì dùng bản cũ; chưa có bản nào thì 503.
 */
public class HttpRegionDirectory implements RegionDirectory {
  record Region(String code, String name) {}

  record Regions(List<Region> provinces, List<Region> destinations) {}

  private final RestClient http;
  private final String baseUrl;
  private final Duration ttl;
  private final Clock clock;
  private volatile Map<DestinationCode, DestinationRef> cache;
  private volatile Instant fetchedAt;

  public HttpRegionDirectory(RestClient http, String baseUrl, Duration ttl, Clock clock) {
    this.http = http;
    this.baseUrl = baseUrl;
    this.ttl = ttl;
    this.clock = clock;
  }

  @Override
  public Optional<DestinationRef> find(DestinationCode code) {
    return Optional.ofNullable(regions().get(code));
  }

  private Map<DestinationCode, DestinationRef> regions() {
    var current = cache;
    Instant now = clock.instant();
    if (current != null && now.isBefore(fetchedAt.plus(ttl))) {
      return current;
    }
    synchronized (this) {
      if (cache != null && now.isBefore(fetchedAt.plus(ttl))) {
        return cache;
      }
      try {
        cache = load();
        fetchedAt = now;
      } catch (RestClientException | IllegalStateException e) {
        if (cache == null) {
          throw new DependencyUnavailableException("place-service", e);
        }
      }
      return cache;
    }
  }

  private Map<DestinationCode, DestinationRef> load() {
    Regions body = http.get().uri(baseUrl + "/api/places/regions").retrieve().body(Regions.class);
    if (body == null || body.provinces() == null || body.destinations() == null) {
      throw new IllegalStateException("regions rỗng");
    }
    var out = new HashMap<DestinationCode, DestinationRef>();
    put(out, DestinationKind.PROVINCE, body.provinces());
    put(out, DestinationKind.DESTINATION, body.destinations());
    return Map.copyOf(out);
  }

  private static void put(
      Map<DestinationCode, DestinationRef> out, DestinationKind kind, List<Region> regions) {
    for (Region r : regions) {
      out.put(new DestinationCode(kind, r.code()), new DestinationRef(kind, r.code(), r.name()));
    }
  }
}
