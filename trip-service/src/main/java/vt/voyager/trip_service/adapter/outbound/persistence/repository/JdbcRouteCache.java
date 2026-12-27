package vt.voyager.trip_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.trip_service.domain.port.RouteCache;
import vt.voyager.trip_service.domain.value.Coordinates;
import vt.voyager.trip_service.domain.value.Route;
import vt.voyager.trip_service.domain.value.RouteSource;

/** Bảng {@code route_cache}: khoá là 4 toạ độ làm tròn 5 chữ số (khoảng 1 m). */
@Repository
public class JdbcRouteCache implements RouteCache {
  private final JdbcClient jdbc;

  public JdbcRouteCache(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  static BigDecimal key(double value) {
    return BigDecimal.valueOf(value).setScale(5, RoundingMode.HALF_UP);
  }

  @Override
  public Optional<Route> find(Coordinates from, Coordinates to, Instant notBefore) {
    return jdbc.sql(
            """
            select duration_s, distance_m, geometry from route_cache
            where from_lat = :fromLat and from_lng = :fromLng and to_lat = :toLat and to_lng = :toLng
              and fetched_at >= :notBefore
            """)
        .param("fromLat", key(from.latitude()))
        .param("fromLng", key(from.longitude()))
        .param("toLat", key(to.latitude()))
        .param("toLng", key(to.longitude()))
        .param("notBefore", OffsetDateTime.ofInstant(notBefore, ZoneOffset.UTC))
        .query(
            (rs, i) ->
                new Route(
                    rs.getInt("duration_s"),
                    rs.getInt("distance_m"),
                    rs.getString("geometry"),
                    RouteSource.OSRM))
        .optional();
  }

  @Override
  public void put(Coordinates from, Coordinates to, Route route, Instant fetchedAt) {
    jdbc.sql(
            """
            insert into route_cache (from_lat, from_lng, to_lat, to_lng, duration_s, distance_m,
              geometry, fetched_at)
            values (:fromLat, :fromLng, :toLat, :toLng, :duration, :distance, :geometry, :at)
            on conflict (from_lat, from_lng, to_lat, to_lng) do update set
              duration_s = excluded.duration_s, distance_m = excluded.distance_m,
              geometry = excluded.geometry, fetched_at = excluded.fetched_at
            """)
        .param("fromLat", key(from.latitude()))
        .param("fromLng", key(from.longitude()))
        .param("toLat", key(to.latitude()))
        .param("toLng", key(to.longitude()))
        .param("duration", route.durationSeconds())
        .param("distance", route.distanceMeters())
        .param("geometry", route.geometry())
        .param("at", OffsetDateTime.ofInstant(fetchedAt, ZoneOffset.UTC))
        .update();
  }
}
