package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-004 (phần không có Activity), FR-004, FR-008: sửa, xoá, quyền. */
class TripEditIntegrationTest extends ApiTestSupport {
  private static final String FULL =
      """
      {"name":"Hà Giang 3 ngày","startDate":"2027-03-01","endDate":"2027-03-03","travelers":4,
       "budgetVnd":20000000,"goals":["NATURE"],"goalNote":"săn mây","description":"mô tả",
       "destinations":[{"kind":"PROVINCE","code":"TUYEN_QUANG"}]}""";

  @Test
  void patchReplacesTheDetailsAndBumpsTheRevision() {
    var owner = person();
    var trip = createTrip(owner, FULL);

    var response =
        call(
            "PATCH",
            "/api/trips/" + trip,
            owner,
            """
            {"name":"Hà Giang mới","startDate":"2027-03-05","endDate":"2027-03-06","travelers":3}""",
            "\"1\"");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(etag(response)).isEqualTo("\"2\"");
    var body = body(response);
    assertThat(body.path("name").asString()).isEqualTo("Hà Giang mới");
    assertThat(body.path("startDate").asString()).isEqualTo("2027-03-05");
    assertThat(body.path("dayCount").asInt()).isEqualTo(2);
    assertThat(body.path("travelers").asInt()).isEqualTo(3);
    assertThat(body.path("revision").asLong()).isEqualTo(2);
    assertThat(body.path("movedToUnscheduled").asInt(-1)).isZero();
    // null xoá mô tả, ngân sách, mục tiêu; điểm đến không đổi qua PATCH.
    assertThat(body.path("description").isNull()).isTrue();
    assertThat(body.path("budgetVnd").isNull()).isTrue();
    assertThat(body.path("goals").size()).isZero();
    assertThat(body.path("destinations").get(0).path("code").asString()).isEqualTo("TUYEN_QUANG");
    assertThat(revision(trip)).isEqualTo(2);
  }

  @Test
  void patchCanDropTheDates() {
    var owner = person();
    var trip = createTrip(owner, FULL);

    var response =
        call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"Chưa chốt ngày\"}", "\"1\"");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(body(response).path("startDate").isNull()).isTrue();
    assertThat(body(response).path("dayCount").asInt()).isZero();
  }

  @Test
  void invalidPatchChangesNothing() {
    var owner = person();
    var trip = createTrip(owner);

    var response = call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"\"}", "\"1\"");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION");
    assertThat(body(response).path("errors").get(0).path("field").asString()).isEqualTo("name");
    assertThat(revision(trip)).isEqualTo(1);
  }

  @Test
  void finishedTripIsReadOnly() {
    var owner = person();
    var trip = createTrip(owner);
    setStatus(trip, "COMPLETED");

    var response = call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"X\"}", "\"1\"");

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(code(response)).isEqualTo("TRIP_READ_ONLY");
    assertThat(revision(trip)).isEqualTo(1);
  }

  @Test
  void patchNeedsIfMatch() {
    var owner = person();
    var trip = createTrip(owner);

    var response = call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"X\"}");

    assertThat(response.statusCode()).isEqualTo(428);
    assertThat(code(response)).isEqualTo("PRECONDITION_REQUIRED");
  }

  @Test
  void editorMayEditViewerMayNotOutsiderSeesNothing() {
    var owner = person();
    var editor = person();
    var viewer = person();
    var trip = createTrip(owner);
    addMember(trip, editor, "EDITOR");
    addMember(trip, viewer, "VIEWER");

    assertThat(call("PATCH", "/api/trips/" + trip, viewer, "{\"name\":\"V\"}", "\"1\"").statusCode())
        .isEqualTo(403);
    assertThat(call("PATCH", "/api/trips/" + trip, person(), "{\"name\":\"O\"}", "\"1\"").statusCode())
        .isEqualTo(404);
    assertThat(call("PATCH", "/api/trips/" + trip, editor, "{\"name\":\"E\"}", "\"1\"").statusCode())
        .isEqualTo(200);
    // EDITOR không được xoá (RULE-02).
    assertThat(call("DELETE", "/api/trips/" + trip, editor, null, "\"2\"").statusCode())
        .isEqualTo(403);
  }

  @Test
  void onlyDraftOrCancelledTripsCanBeDeleted() {
    var owner = person();
    var trip = createTrip(owner, FULL);
    setStatus(trip, "PLANNING");

    var refused = call("DELETE", "/api/trips/" + trip, owner, null, "\"1\"");
    assertThat(refused.statusCode()).isEqualTo(409);
    assertThat(code(refused)).isEqualTo("NOT_DELETABLE");

    setStatus(trip, "CANCELLED");
    addActivity(trip, null);
    var deleted = call("DELETE", "/api/trips/" + trip, owner, null, "\"1\"");
    assertThat(deleted.statusCode()).isEqualTo(204);
    assertThat(call("GET", "/api/trips/" + trip, owner).statusCode()).isEqualTo(404);
    for (String table :
        new String[] {"trip_members", "trip_destinations", "itinerary_activities"}) {
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from " + table + " where trip_id = ?", Integer.class, trip))
          .as(table)
          .isZero();
    }
  }

  @Test
  void deleteOfAnUnknownTripIsNotFound() {
    assertThat(call("DELETE", "/api/trips/" + UUID.randomUUID(), person(), null, "\"1\"").statusCode())
        .isEqualTo(404);
  }

  /** TC-004 bước 1–3: rút ngắn chuyến dời Activity của ngày bị bỏ vào cuối Unscheduled. */
  @Test
  void shorteningMovesLateActivitiesToUnscheduled() {
    var owner = person();
    var trip =
        createTrip(
            owner, "{\"name\":\"Ba ngày\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}");
    String path = "/api/trips/" + trip + "/itinerary/activities";
    String[] bodies = {
      "{\"title\":\"X\",\"dayIndex\":1,\"startTime\":\"08:00\",\"endTime\":\"09:00\"}",
      "{\"title\":\"W\"}",
      "{\"title\":\"Y\",\"dayIndex\":3,\"startTime\":\"08:00\",\"endTime\":\"09:00\"}",
      "{\"title\":\"Z\",\"dayIndex\":3,\"startTime\":\"10:00\",\"endTime\":\"11:00\"}"
    };
    for (String b : bodies) {
      assertThat(call("POST", path, owner, b, "\"" + revision(trip) + "\"").statusCode()).isEqualTo(201);
    }

    var shorter =
        call(
            "PATCH",
            "/api/trips/" + trip,
            owner,
            "{\"name\":\"Ba ngày\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-02\"}",
            "\"" + revision(trip) + "\"");
    assertThat(shorter.statusCode()).isEqualTo(200);
    assertThat(body(shorter).path("movedToUnscheduled").asInt()).isEqualTo(2);
    var itinerary = body(call("GET", "/api/trips/" + trip + "/itinerary", owner));
    var unscheduled = new java.util.ArrayList<String>();
    itinerary.path("unscheduled").forEach(a -> unscheduled.add(a.path("title").asString()));
    assertThat(unscheduled).containsExactly("W", "Y", "Z");
    assertThat(itinerary.path("unscheduled").get(1).path("startTime").isMissingNode()
            || itinerary.path("unscheduled").get(1).path("startTime").isNull())
        .isTrue();
    var day1 = itinerary.path("days").get(0).path("activities").get(0);
    assertThat(day1.path("title").asString()).isEqualTo("X");
    assertThat(day1.path("startTime").asString()).isEqualTo("08:00");

    var moved =
        call(
            "PATCH",
            "/api/trips/" + trip,
            owner,
            "{\"name\":\"Ba ngày\",\"startDate\":\"2027-03-05\",\"endDate\":\"2027-03-06\"}",
            "\"" + revision(trip) + "\"");
    assertThat(body(moved).path("movedToUnscheduled").asInt()).isZero();
    var after = body(call("GET", "/api/trips/" + trip + "/itinerary", owner));
    assertThat(after.path("days").get(0).path("date").asString()).isEqualTo("2027-03-05");
    assertThat(after.path("days").get(0).path("activities").get(0).path("title").asString())
        .isEqualTo("X");

    var undated =
        call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"Ba ngày\"}", "\"" + revision(trip) + "\"");
    assertThat(body(undated).path("movedToUnscheduled").asInt()).isEqualTo(1);
  }
}
