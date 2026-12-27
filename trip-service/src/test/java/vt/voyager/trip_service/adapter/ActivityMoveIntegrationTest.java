package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-010, FR-010: đổi thứ tự và đổi ngày qua API. Trip 01/03–03/03: ngày 1 [A, B, C], ngày 2 [D]. */
class ActivityMoveIntegrationTest extends ApiTestSupport {
  private Person owner;
  private UUID trip;
  private final java.util.Map<String, String> ids = new java.util.HashMap<>();

  private void setUp() {
    owner = person();
    trip =
        createTrip(
            owner, "{\"name\":\"Đà Nẵng\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}");
    add("A", 1, "08:00", "09:00");
    add("B", 1, "10:00", "11:00");
    add("C", 1, "12:00", "13:00");
    add("D", 2, "08:00", "09:00");
  }

  private void add(String title, int day, String start, String end) {
    var response =
        call(
            "POST",
            "/api/trips/" + trip + "/itinerary/activities",
            owner,
            "{\"title\":\"%s\",\"dayIndex\":%d,\"startTime\":\"%s\",\"endTime\":\"%s\"}"
                .formatted(title, day, start, end),
            "\"" + revision(trip) + "\"");
    assertThat(response.statusCode()).isEqualTo(201);
    body(response)
        .path("days")
        .get(day - 1)
        .path("activities")
        .forEach(a -> ids.put(a.path("title").asString(), a.path("id").asString()));
  }

  private HttpResponse<String> move(String title, String body) {
    return call(
        "PATCH",
        "/api/trips/" + trip + "/itinerary/activities/" + ids.get(title),
        owner,
        body,
        "\"" + revision(trip) + "\"");
  }

  private static List<String> titles(JsonNode group) {
    var out = new ArrayList<String>();
    group.forEach(a -> out.add(a.path("title").asString()));
    return out;
  }

  private static List<Integer> positions(JsonNode group) {
    var out = new ArrayList<Integer>();
    group.forEach(a -> out.add(a.path("position").asInt()));
    return out;
  }

  private JsonNode day(HttpResponse<String> r, int index) {
    return body(r).path("days").get(index - 1).path("activities");
  }

  @Test
  void reordersAndMovesBetweenDays() {
    setUp();
    var first = move("C", "{\"position\":0}");
    assertThat(titles(day(first, 1))).containsExactly("C", "A", "B");
    assertThat(positions(day(first, 1))).containsExactly(0, 1, 2);

    var second = move("B", "{\"dayIndex\":2,\"position\":0}");
    assertThat(titles(day(second, 1))).containsExactly("C", "A");
    assertThat(positions(day(second, 1))).containsExactly(0, 1);
    assertThat(titles(day(second, 2))).containsExactly("B", "D");
    assertThat(day(second, 2).get(0).path("startTime").asString()).isEqualTo("10:00");

    var unscheduled = move("A", "{\"dayIndex\":null}");
    var u = body(unscheduled).path("unscheduled").get(0);
    assertThat(u.path("title").asString()).isEqualTo("A");
    assertThat(u.path("startTime").isMissingNode() || u.path("startTime").isNull()).isTrue();

    // Từ Unscheduled vào ngày 2 không gửi giờ: sau D (09:00) và B (11:00) → 11:00–12:00.
    var back = move("A", "{\"dayIndex\":2}");
    var a = day(back, 2).get(2);
    assertThat(a.path("title").asString()).isEqualTo("A");
    assertThat(a.path("startTime").asString()).isEqualTo("11:00");
    assertThat(a.path("endTime").asString()).isEqualTo("12:00");
  }

  @Test
  void positionPastTheEndGoesLastNegativeIsRejectedSamePlaceStillBumps() {
    setUp();
    var last = move("A", "{\"position\":99}");
    assertThat(titles(day(last, 1))).containsExactly("B", "C", "A");

    var negative = move("A", "{\"position\":-1}");
    assertThat(negative.statusCode()).isEqualTo(400);
    assertThat(code(negative)).isEqualTo("VALIDATION");

    long before = revision(trip);
    var same = move("A", "{\"position\":2}");
    assertThat(same.statusCode()).isEqualTo(200);
    assertThat(titles(day(same, 1))).containsExactly("B", "C", "A");
    assertThat(revision(trip)).isEqualTo(before + 1);

    var outside = move("A", "{\"dayIndex\":4}");
    assertThat(code(outside)).isEqualTo("DAY_OUT_OF_RANGE");
    var notNumber = move("A", "{\"position\":\"first\"}");
    assertThat(notNumber.statusCode()).isEqualTo(400);
    var clearAndSet = move("A", "{\"clearTime\":true,\"startTime\":\"08:00\",\"endTime\":\"09:00\"}");
    assertThat(clearAndSet.statusCode()).isEqualTo(400);
  }
}
