package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-013, FR-012, TC-009 bước 2: Travel Leg từ OSRM giả, cache, ước tính, circuit; giờ mặc định. */
class TravelLegIntegrationTest extends ApiTestSupport {
  private static final String DATED =
      "{\"name\":\"Đà Nẵng\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}";

  /** Toạ độ riêng cho mỗi test để cache của test khác không chen vào. */
  private static double[] spot() {
    var r = ThreadLocalRandom.current();
    return new double[] {10 + r.nextDouble(10), 103 + r.nextDouble(4)};
  }

  private UUID place(String name, Integer minutes, double[] at) {
    return PLACES.addPlace(name, minutes, at[0], at[1]);
  }

  private HttpResponse<String> add(UUID trip, Person who, String body) {
    return call(
        "POST",
        "/api/trips/" + trip + "/itinerary/activities",
        who,
        body,
        "\"" + revision(trip) + "\"");
  }

  private JsonNode day1(Person who, UUID trip) {
    return body(call("GET", "/api/trips/" + trip + "/itinerary", who)).path("days").get(0);
  }

  @Test
  void osrmLegIsCachedAndDrivesDefaultTimes() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    double[] a = spot();
    double[] b = {a[0] + 0.1, a[1] + 0.1};
    var p1 = place("P1", 90, a);
    var p2 = place("P2", null, b);
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    var second = add(trip, owner, "{\"placeId\":\"" + p2 + "\",\"dayIndex\":1}");

    // 09:30 + 37 phút → 10:07 → làm tròn lên 10:10; P2 không có thời lượng → 60 phút.
    var p2View = body(second).path("days").get(0).path("activities").get(1);
    assertThat(p2View.path("startTime").asString()).isEqualTo("10:10");
    assertThat(p2View.path("endTime").asString()).isEqualTo("11:10");
    assertThat(OSRM.requests.getFirst())
        .isEqualTo(
            "/route/v1/driving/%s,%s;%s,%s?overview=full&geometries=polyline6"
                .formatted(a[1], a[0], b[1], b[0]));

    var leg = body(second).path("days").get(0).path("legs").get(0);
    assertThat(leg.path("durationSeconds").asLong()).isEqualTo(2220);
    assertThat(leg.path("distanceMeters").asLong()).isEqualTo(31400);
    assertThat(leg.path("source").asString()).isEqualTo("OSRM");
    assertThat(leg.path("geometry").asString()).isEqualTo("_p~iF~ps|U_ulLnnqC");
    assertThat(body(second).path("summary").path("travelSeconds").asLong()).isEqualTo(2220);
    assertThat(body(second).path("summary").path("travelMeters").asLong()).isEqualTo(31400);
    int cached =
        jdbc.queryForObject(
            "select count(*) from route_cache where from_lat = round(?::numeric, 5)",
            Integer.class,
            a[0]);
    assertThat(cached).isEqualTo(1);

    int before = OSRM.requests.size();
    day1(owner, trip);
    assertThat(OSRM.requests).hasSize(before);

    // Cache quá 30 ngày thì gọi lại.
    CLOCK.advance(Duration.ofDays(31));
    day1(owner, trip);
    assertThat(OSRM.requests).hasSize(before + 1);
  }

  @Test
  void tightGapWarnsAboutTravelTime() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    double[] a = spot();
    var p1 = place("P1", 60, a);
    var p2 = place("P2", 60, new double[] {a[0] + 0.1, a[1]});
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1,\"startTime\":\"08:00\",\"endTime\":\"09:00\"}");
    add(trip, owner, "{\"placeId\":\"" + p2 + "\",\"dayIndex\":1,\"startTime\":\"09:30\",\"endTime\":\"10:30\"}");

    var second = day1(owner, trip).path("activities").get(1);
    var warning = second.path("warnings").get(0);
    assertThat(warning.path("code").asString()).isEqualTo("TRAVEL_TIME");
    // 2 220 giây = 37 phút; khoảng trống 30 phút.
    assertThat(warning.path("requiredMinutes").asInt()).isEqualTo(37);
  }

  @Test
  void noRouteFallsBackToAnUncachedEstimate() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    OSRM.code = "NoRoute";
    double[] a = spot();
    var p1 = place("P1", 60, a);
    var p2 = place("P2", 60, new double[] {a[0], a[1] + 0.1});
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    add(trip, owner, "{\"title\":\"Cà phê\",\"dayIndex\":1}");
    add(trip, owner, "{\"placeId\":\"" + p2 + "\",\"dayIndex\":1}");

    var day = day1(owner, trip);
    // [P1, Custom, P2] → một Travel Leg P1→P2.
    assertThat(day.path("legs").size()).isEqualTo(1);
    var leg = day.path("legs").get(0);
    assertThat(leg.path("source").asString()).isEqualTo("ESTIMATE");
    assertThat(leg.path("fromActivityId").asString())
        .isEqualTo(day.path("activities").get(0).path("id").asString());
    assertThat(leg.path("toActivityId").asString())
        .isEqualTo(day.path("activities").get(2).path("id").asString());
    assertThat(leg.path("geometry").asString()).isNotBlank();
    int cached =
        jdbc.queryForObject(
            "select count(*) from route_cache where from_lat = round(?::numeric, 5)",
            Integer.class,
            a[0]);
    assertThat(cached).isZero();
  }

  @Test
  void samePlaceTwiceIsAZeroLegWithoutCallingOsrm() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    var p1 = place("P1", 60, spot());
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");

    var day = day1(owner, trip);
    assertThat(day.path("legs").get(0).path("durationSeconds").asLong()).isZero();
    assertThat(day.path("activities").get(1).path("startTime").asString()).isEqualTo("09:00");
    assertThat(OSRM.requests).isEmpty();
  }

  @Test
  void hangingOsrmOpensTheCircuit() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    OSRM.delayMillis = 5000;
    double[] base = spot();
    for (int i = 0; i < 7; i++) {
      var p = place("P" + i, 30, new double[] {base[0] + i * 0.05, base[1]});
      add(trip, owner, "{\"placeId\":\"" + p + "\"}");
    }
    // Đưa 7 Place vào ngày 1 không qua giờ mặc định (đang ở Unscheduled), rồi mới đọc.
    jdbc.update(
        "update itinerary_activities set day_index = 1 where trip_id = ? and day_index is null",
        trip);
    OSRM.requests.clear();

    long started = System.nanoTime();
    var day = day1(owner, trip);
    long millis = (System.nanoTime() - started) / 1_000_000;
    assertThat(millis).isLessThan(3000);
    assertThat(day.path("legs").size()).isEqualTo(6);
    day.path("legs").forEach(l -> assertThat(l.path("source").asString()).isEqualTo("ESTIMATE"));
    assertThat(OSRM.requests).hasSize(1);
  }

  @org.springframework.beans.factory.annotation.Autowired
  vt.voyager.trip_service.domain.port.RouteCache cache;

  /** Khoá cache làm tròn 5 chữ số: hai toạ độ lệch dưới 1 m dùng chung một dòng. */
  @Test
  void cacheKeyIsRoundedToFiveDecimals() {
    var to = new vt.voyager.trip_service.domain.value.Coordinates(21.5, 105.5);
    var route =
        new vt.voyager.trip_service.domain.value.Route(
            60, 1000, "g", vt.voyager.trip_service.domain.value.RouteSource.OSRM);
    var now = CLOCK.instant();
    cache.put(new vt.voyager.trip_service.domain.value.Coordinates(21.000004, 105.0), to, route, now);
    var found =
        cache.find(
            new vt.voyager.trip_service.domain.value.Coordinates(21.000001, 105.0),
            to,
            now.minus(Duration.ofDays(30)));
    assertThat(found).contains(route);
    assertThat(cache.find(new vt.voyager.trip_service.domain.value.Coordinates(21.00001, 105.0), to, now.minus(Duration.ofDays(30))))
        .isEmpty();
  }

  /** OSRM trả mã HTTP lạ → ước tính, circuit vẫn đóng. */
  @Test
  void oddStatusFallsBackWithoutOpeningTheCircuit() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    OSRM.status = 500;
    double[] a = spot();
    var p1 = place("P1", 60, a);
    var p2 = place("P2", 60, new double[] {a[0] + 0.1, a[1]});
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    add(trip, owner, "{\"placeId\":\"" + p2 + "\",\"dayIndex\":1}");
    int before = OSRM.requests.size();
    var day = day1(owner, trip);
    assertThat(day.path("legs").get(0).path("source").asString()).isEqualTo("ESTIMATE");
    assertThat(OSRM.requests).hasSize(before + 1);
  }
}
