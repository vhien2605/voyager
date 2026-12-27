package vt.voyager.trip_service.adapter.outbound.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Optional;
import org.springframework.web.client.RestClient;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;
import vt.voyager.trip_service.domain.value.RouteSource;

/**
 * {@code GET /route/v1/driving/{lng1},{lat1};{lng2},{lat2}} của OSRM tự host (ADR-031). Mã khác
 * {@code Ok} thì rỗng; lỗi mạng và timeout ném ra để {@link FallbackRoutePlanner} mở circuit.
 */
public class OsrmRoutePlanner {
  @JsonIgnoreProperties(ignoreUnknown = true)
  record Reply(String code, List<Leg> routes) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Leg(double duration, double distance, String geometry) {}

  private final RestClient http;
  private final String baseUrl;

  public OsrmRoutePlanner(RestClient http, String baseUrl) {
    this.http = http;
    this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
  }

  public Optional<Route> route(Coordinates from, Coordinates to) {
    String path =
        "/route/v1/driving/%s,%s;%s,%s?overview=full&geometries=polyline6"
            .formatted(from.longitude(), from.latitude(), to.longitude(), to.latitude());
    Reply reply =
        http.get()
            .uri(baseUrl + path)
            .exchange(
                (request, response) ->
                    response.getStatusCode().is2xxSuccessful()
                            || response.getStatusCode().value() == 400
                        ? response.bodyTo(Reply.class)
                        : null);
    if (reply == null || !"Ok".equals(reply.code()) || reply.routes() == null
        || reply.routes().isEmpty()) {
      return Optional.empty();
    }
    Leg leg = reply.routes().getFirst();
    return Optional.of(
        new Route(
            (int) Math.round(leg.duration()),
            (int) Math.round(leg.distance()),
            leg.geometry(),
            RouteSource.OSRM));
  }
}
