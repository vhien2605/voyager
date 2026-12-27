package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * TC-009 (trừ giờ theo Travel Leg, có ở TASK-004), FR-009, TC-006 bước 3: thêm, sửa, xoá Activity.
 * Trip 01/03–03/03.
 */
class ActivityApiIntegrationTest extends ApiTestSupport {
  private static final String DATED =
      "{\"name\":\"Đà Nẵng\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}";

  @AfterEach
  void resetPlaces() {
    PLACES.placeStatus = 0;
    PLACES.placeDelayMillis = 0;
  }

  private HttpResponse<String> add(UUID trip, Person who, String body) {
    return call(
        "POST",
        "/api/trips/" + trip + "/itinerary/activities",
        who,
        body,
        "\"" + revision(trip) + "\"");
  }

  private JsonNode day(HttpResponse<String> response, int index) {
    return body(response).path("days").get(index - 1);
  }

  private int activityCount(UUID trip) {
    return jdbc.queryForObject(
        "select count(*) from itinerary_activities where trip_id = ?", Integer.class, trip);
  }

  @Test
  void placeOnAnEmptyDayStartsAtEightWithASnapshot() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    var p1 = PLACES.addPlace("Chùa Cầu", 90, 15.877, 108.326);

    var response = add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(etag(response)).isEqualTo("\"2\"");
    var a = day(response, 1).path("activities").get(0);
    assertThat(a.path("kind").asString()).isEqualTo("PLACE");
    assertThat(a.path("title").asString()).isEqualTo("Chùa Cầu");
    assertThat(a.path("startTime").asString()).isEqualTo("08:00");
    assertThat(a.path("endTime").asString()).isEqualTo("09:30");
    assertThat(a.path("position").asInt()).isZero();
    var place = a.path("place");
    assertThat(place.path("id").asString()).isEqualTo(p1.toString());
    assertThat(place.path("latitude").asDouble()).isEqualTo(15.877);
    assertThat(place.path("photo").path("thumbnailUrl").asString()).isEqualTo("https://cdn/t.jpg");
    assertThat(place.path("missing").asBoolean()).isFalse();
    assertThat(day(response, 1).path("date").asString()).isEqualTo("2027-03-01");
    assertThat(body(response).path("days").size()).isEqualTo(3);
    assertThat(body(response).path("summary").path("activityCount").asInt()).isEqualTo(1);
    // Snapshot lưu trong DB: đọc lại không gọi place-service.
    int calls = PLACES.placeCalls.get();
    var view = call("GET", "/api/trips/" + trip + "/itinerary", owner);
    assertThat(view.statusCode()).isEqualTo(200);
    assertThat(etag(view)).isEqualTo("\"2\"");
    assertThat(day(view, 1).path("activities").get(0).path("place").path("name").asString())
        .isEqualTo("Chùa Cầu");
    assertThat(PLACES.placeCalls.get()).isEqualTo(calls);
  }

  @Test
  void fullDayLeavesTheNewPlaceWithoutTimesAndCustomHasNoPlace() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    add(trip, owner, "{\"title\":\"Tối\",\"dayIndex\":2,\"startTime\":\"22:00\",\"endTime\":\"23:30\"}");
    var p3 = PLACES.addPlace("Chợ đêm", 60, 16.06, 108.22);

    var late = add(trip, owner, "{\"placeId\":\"" + p3 + "\",\"dayIndex\":2}");
    var added = day(late, 2).path("activities").get(1);
    assertThat(added.path("startTime").isMissingNode() || added.path("startTime").isNull()).isTrue();

    var lunch =
        add(
            trip,
            owner,
            "{\"title\":\"Ăn trưa\",\"dayIndex\":1,\"startTime\":\"12:00\",\"endTime\":\"13:00\"}");
    var custom = day(lunch, 1).path("activities").get(0);
    assertThat(custom.path("kind").asString()).isEqualTo("CUSTOM");
    assertThat(custom.path("title").asString()).isEqualTo("Ăn trưa");
    assertThat(custom.path("place").isMissingNode() || custom.path("place").isNull()).isTrue();
    assertThat(custom.path("startTime").asString()).isEqualTo("12:00");
  }

  @Test
  void invalidInputCreatesNothing() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    var p1 = PLACES.addPlace("P", null, 16, 108);
    String[] bad = {
      "{\"placeId\":\"" + p1 + "\",\"title\":\"x\",\"dayIndex\":1}",
      "{\"dayIndex\":1}",
      "{\"title\":\"x\",\"dayIndex\":1,\"startTime\":\"09:00\"}",
      "{\"title\":\"x\",\"dayIndex\":1,\"startTime\":\"09:00\",\"endTime\":\"09:00\"}",
      "{\"title\":\"x\",\"startTime\":\"09:00\",\"endTime\":\"10:00\"}",
      "{\"title\":\"" + "x".repeat(121) + "\"}",
      "{\"title\":\"x\",\"note\":\"" + "n".repeat(501) + "\"}",
      "{\"title\":\"x\",\"dayIndex\":1,\"startTime\":\"9h\",\"endTime\":\"10:00\"}"
    };
    for (String body : bad) {
      var response = add(trip, owner, body);
      assertThat(response.statusCode()).as(body).isEqualTo(400);
      assertThat(code(response)).as(body).isEqualTo("VALIDATION");
    }
    var requiresDay = add(trip, owner, bad[4]);
    assertThat(body(requiresDay).path("errors").get(0).path("code").asString())
        .isEqualTo("REQUIRES_DAY");
    for (int dayIndex : new int[] {0, 4}) {
      var response = add(trip, owner, "{\"title\":\"x\",\"dayIndex\":" + dayIndex + "}");
      assertThat(response.statusCode()).isEqualTo(422);
      assertThat(code(response)).isEqualTo("DAY_OUT_OF_RANGE");
    }
    assertThat(activityCount(trip)).isZero();
    assertThat(revision(trip)).isEqualTo(1);
  }

  @Test
  void tripWithoutDatesOnlyHasUnscheduled() {
    var owner = person();
    var trip = createTrip(owner);
    var p1 = PLACES.addPlace("P", 90, 16, 108);

    var response = add(trip, owner, "{\"placeId\":\"" + p1 + "\"}");
    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(body(response).path("days").size()).isZero();
    assertThat(body(response).path("unscheduled").get(0).path("title").asString()).isEqualTo("P");

    var refused = add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    assertThat(code(refused)).isEqualTo("DAY_OUT_OF_RANGE");
  }

  @Test
  void placeServiceProblemsCreateNothing() {
    var owner = person();
    var trip = createTrip(owner, DATED);

    var unknown = add(trip, owner, "{\"placeId\":\"" + UUID.randomUUID() + "\",\"dayIndex\":1}");
    assertThat(unknown.statusCode()).isEqualTo(422);
    assertThat(code(unknown)).isEqualTo("PLACE_NOT_FOUND");

    var p1 = PLACES.addPlace("P", 90, 16, 108);
    PLACES.placeStatus = 500;
    var broken = add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    assertThat(broken.statusCode()).isEqualTo(503);
    assertThat(code(broken)).isEqualTo("DEPENDENCY_UNAVAILABLE");

    PLACES.placeStatus = 0;
    PLACES.placeDelayMillis = 3000;
    long started = System.nanoTime();
    var slow = add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    long millis = (System.nanoTime() - started) / 1_000_000;
    assertThat(slow.statusCode()).isEqualTo(503);
    assertThat(millis).isLessThan(2500);

    assertThat(activityCount(trip)).isZero();
    assertThat(revision(trip)).isEqualTo(1);
  }

  @Test
  void atMostThreeHundredActivities() {
    var owner = person();
    var trip = createTrip(owner);
    for (int i = 0; i < 300; i++) {
      addActivity(trip, null);
    }
    var response = add(trip, owner, "{\"title\":\"một nữa\"}");
    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(code(response)).isEqualTo("LIMIT_EXCEEDED");
  }

  @Test
  void patchTimesNoteTitleAndDelete() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    var p1 = PLACES.addPlace("P1", 90, 16, 108);
    add(trip, owner, "{\"placeId\":\"" + p1 + "\",\"dayIndex\":1}");
    var added = add(trip, owner, "{\"title\":\"Cà phê\",\"dayIndex\":1}");
    String placeId = day(added, 1).path("activities").get(0).path("id").asString();
    String coffeeId = day(added, 1).path("activities").get(1).path("id").asString();
    // Giờ mặc định sau P1 (09:30), không Travel Leg vì là việc tự do.
    assertThat(day(added, 1).path("activities").get(1).path("startTime").asString())
        .isEqualTo("09:30");
    String path = "/api/trips/" + trip + "/itinerary/activities/";

    var retimed =
        call(
            "PATCH",
            path + placeId,
            owner,
            "{\"startTime\":\"09:00\",\"endTime\":\"10:00\",\"note\":\"mua vé trước\"}",
            "\"" + revision(trip) + "\"");
    assertThat(retimed.statusCode()).isEqualTo(200);
    var p = day(retimed, 1).path("activities").get(0);
    assertThat(p.path("startTime").asString()).isEqualTo("09:00");
    assertThat(p.path("note").asString()).isEqualTo("mua vé trước");
    // 09:00–10:00 chồng 09:30–10:30 của Cà phê.
    assertThat(p.path("warnings").get(0).path("code").asString()).isEqualTo("OVERLAP");
    assertThat(day(retimed, 1).path("warningCount").asInt()).isEqualTo(2);

    var cleared =
        call("PATCH", path + placeId, owner, "{\"clearTime\":true}", "\"" + revision(trip) + "\"");
    assertThat(day(cleared, 1).path("activities").get(0).path("startTime").isMissingNode()
            || day(cleared, 1).path("activities").get(0).path("startTime").isNull())
        .isTrue();

    var renamePlace =
        call("PATCH", path + placeId, owner, "{\"title\":\"khác\"}", "\"" + revision(trip) + "\"");
    assertThat(renamePlace.statusCode()).isEqualTo(400);
    var renamed =
        call("PATCH", path + coffeeId, owner, "{\"title\":\"Cà phê muối\"}", "\"" + revision(trip) + "\"");
    assertThat(day(renamed, 1).path("activities").get(1).path("title").asString())
        .isEqualTo("Cà phê muối");

    var deleted = call("DELETE", path + placeId, owner, null, "\"" + revision(trip) + "\"");
    assertThat(deleted.statusCode()).isEqualTo(200);
    var left = day(deleted, 1).path("activities");
    assertThat(left.size()).isEqualTo(1);
    assertThat(left.get(0).path("position").asInt()).isZero();

    var missing =
        call("DELETE", path + UUID.randomUUID(), owner, null, "\"" + revision(trip) + "\"");
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(code(missing)).isEqualTo("ACTIVITY_NOT_FOUND");
    var malformed = call("DELETE", path + "abc", owner, null, "\"" + revision(trip) + "\"");
    assertThat(code(malformed)).isEqualTo("ACTIVITY_NOT_FOUND");
  }

  @Test
  void writesNeedIfMatchAndRightsAndAnEditableTrip() {
    var owner = person();
    var viewer = person();
    var trip = createTrip(owner, DATED);
    addMember(trip, viewer, "VIEWER");
    String path = "/api/trips/" + trip + "/itinerary/activities";

    var noIfMatch = call("POST", path, owner, "{\"title\":\"x\"}");
    assertThat(noIfMatch.statusCode()).isEqualTo(428);
    assertThat(add(trip, viewer, "{\"title\":\"x\"}").statusCode()).isEqualTo(403);
    assertThat(add(trip, person(), "{\"title\":\"x\"}").statusCode()).isEqualTo(404);
    assertThat(call("GET", "/api/trips/" + trip + "/itinerary", viewer).statusCode()).isEqualTo(200);
    assertThat(call("GET", "/api/trips/" + trip + "/itinerary", person()).statusCode()).isEqualTo(404);
    var stale = call("POST", path, owner, "{\"title\":\"x\"}", "\"9\"");
    assertThat(stale.statusCode()).isEqualTo(412);

    setStatus(trip, "COMPLETED");
    var readOnly = add(trip, owner, "{\"title\":\"x\"}");
    assertThat(readOnly.statusCode()).isEqualTo(409);
    assertThat(code(readOnly)).isEqualTo("TRIP_READ_ONLY");
    assertThat(activityCount(trip)).isZero();
  }

  @Test
  void openingHoursProduceMaybeClosed() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    var p = PLACES.addPlace("Bảo tàng", 60, 16, 108);
    var response =
        add(
            trip,
            owner,
            "{\"placeId\":\"" + p + "\",\"dayIndex\":2,\"startTime\":\"16:30\",\"endTime\":\"17:30\"}");
    var warning = day(response, 2).path("activities").get(0).path("warnings").get(0);
    assertThat(warning.path("code").asString()).isEqualTo("MAYBE_CLOSED");
    assertThat(warning.path("openingToday").asString()).isEqualTo("07:00–17:00");
  }

  /** Place thiếu toạ độ, ảnh và giờ mở vẫn thêm được; body hỏng hoặc mã lạ là 503. */
  @Test
  void sparsePlacesAndOddReplies() {
    var owner = person();
    var trip = createTrip(owner, DATED);
    var sparse = UUID.randomUUID();
    PLACES.places.put(
        sparse.toString(),
        "{\"id\":\"" + sparse + "\",\"name\":\"Bãi biển\",\"categories\":null,"
            + "\"latitude\":null,\"longitude\":null,\"openingHours\":null,"
            + "\"suggestedDurationMinutes\":null,\"photos\":[]}");
    var added = add(trip, owner, "{\"placeId\":\"" + sparse + "\",\"dayIndex\":1}");
    assertThat(added.statusCode()).isEqualTo(201);
    var place = day(added, 1).path("activities").get(0).path("place");
    assertThat(place.path("photo").isNull() || place.path("photo").isMissingNode()).isTrue();
    assertThat(day(added, 1).path("activities").get(0).path("endTime").asString()).isEqualTo("09:00");

    var noPhotos = UUID.randomUUID();
    PLACES.places.put(noPhotos.toString(), "{\"id\":\"" + noPhotos + "\",\"name\":\"Chợ\"}");
    assertThat(add(trip, owner, "{\"placeId\":\"" + noPhotos + "\"}").statusCode()).isEqualTo(201);

    var nameless = UUID.randomUUID();
    PLACES.places.put(nameless.toString(), "{\"id\":\"" + nameless + "\"}");
    assertThat(add(trip, owner, "{\"placeId\":\"" + nameless + "\"}").statusCode()).isEqualTo(503);

    var badHours = UUID.randomUUID();
    PLACES.places.put(
        badHours.toString(),
        "{\"id\":\"" + badHours + "\",\"name\":\"X\",\"openingHours\":{\"known\":true,"
            + "\"days\":[{\"dayOfWeek\":1,\"periods\":[{\"opens\":\"7h\",\"closes\":\"9h\"}]}]}}");
    assertThat(add(trip, owner, "{\"placeId\":\"" + badHours + "\"}").statusCode()).isEqualTo(503);

    PLACES.placeStatus = 204;
    assertThat(add(trip, owner, "{\"placeId\":\"" + noPhotos + "\"}").statusCode()).isEqualTo(503);
  }
}
