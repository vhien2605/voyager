package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-015: lưu, xem trước và khôi phục phiên bản lịch trình (FR-014, RULE-13, RULE-22). */
class VersionIntegrationTest extends ApiTestSupport {
  private static final String THREE_DAYS =
      """
      {"name":"Hội An","startDate":"2027-03-01","endDate":"2027-03-03",
       "destinations":[{"kind":"DESTINATION","code":"HOI_AN"}]}
      """;
  private static final String EMPTY_SNAPSHOT =
      "{\"schemaVersion\":1,\"destinations\":[],\"activities\":[]}";

  private String versions(UUID trip) {
    return "/api/trips/" + trip + "/itinerary/versions";
  }

  private String ifMatch(UUID trip) {
    return "\"" + revision(trip) + "\"";
  }

  private HttpResponse<String> save(UUID trip, Person who, String body) {
    return call("POST", versions(trip), who, body, ifMatch(trip));
  }

  private HttpResponse<String> restore(UUID trip, Person who, int number) {
    return call("POST", versions(trip) + "/" + number + "/restore", who, null, ifMatch(trip));
  }

  private void addCustom(UUID trip, Person who, String title, Integer day, String times) {
    String body =
        "{\"title\":\""
            + title
            + "\""
            + (day == null ? "" : ",\"dayIndex\":" + day)
            + (times == null ? "" : "," + times)
            + "}";
    var response =
        call("POST", "/api/trips/" + trip + "/itinerary/activities", who, body, ifMatch(trip));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
  }

  private List<String> titles(JsonNode activities) {
    var titles = new ArrayList<String>();
    activities.forEach(a -> titles.add(a.path("title").asString()));
    return titles;
  }

  private int versionCount(UUID trip) {
    return jdbc.queryForObject(
        "select count(*) from itinerary_versions where trip_id = ?", Integer.class, trip);
  }

  private void insertVersion(UUID trip, int number, String snapshot) {
    jdbc.update(
        """
        insert into itinerary_versions (trip_id, number, kind, created_by, created_at,
          activity_count, snapshot)
        values (?, ?, 'MANUAL', ?, now(), 0, cast(? as jsonb))
        """,
        trip,
        number,
        UUID.randomUUID(),
        snapshot);
  }

  @Test
  void savingThreeTimesListsNewestFirst() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    addCustom(trip, owner, "A", 1, null);

    var first = save(trip, owner, "{\"note\":\"  bản đầu  \"}");
    assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
    assertThat(etag(first)).isEqualTo("\"" + revision(trip) + "\"");
    var v1 = body(first);
    assertThat(v1.path("number").asInt()).isEqualTo(1);
    assertThat(v1.path("kind").asString()).isEqualTo("MANUAL");
    assertThat(v1.path("note").asString()).isEqualTo("bản đầu");
    assertThat(v1.path("activityCount").asInt()).isEqualTo(1);
    assertThat(v1.path("latest").asBoolean()).isTrue();
    assertThat(v1.path("createdBy").path("userId").asString()).isEqualTo(owner.id().toString());
    assertThat(v1.path("createdBy").path("role").asString()).isEqualTo("OWNER");
    assertThat(v1.path("createdAt").asString()).isNotBlank();
    assertThat(save(trip, owner, "{}").statusCode()).isEqualTo(201);
    var third = save(trip, owner, null);
    assertThat(third.statusCode()).isEqualTo(201);
    assertThat(body(third).has("note")).isFalse();

    var list = call("GET", versions(trip), owner);

    assertThat(list.statusCode()).isEqualTo(200);
    var numbers = new ArrayList<Integer>();
    body(list).forEach(v -> numbers.add(v.path("number").asInt()));
    assertThat(numbers).containsExactly(3, 2, 1);
    assertThat(body(list).get(0).path("latest").asBoolean()).isTrue();
    assertThat(body(list).get(1).path("latest").asBoolean()).isFalse();
    assertThat(body(list).get(2).path("latest").asBoolean()).isFalse();
  }

  @Test
  void restoreBringsBackTheOldItineraryAndKeepsABeforeRestoreVersion() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    addCustom(trip, owner, "A", 1, "\"startTime\":\"09:00\",\"endTime\":\"10:00\"");
    save(trip, owner, "{}");
    addCustom(trip, owner, "B", 1, null);
    addCustom(trip, owner, "C", null, null);
    call("PUT", "/api/trips/" + trip + "/destinations", owner, "{\"destinations\":[]}", ifMatch(trip));
    long before = revision(trip);

    var response = restore(trip, owner, 1);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(etag(response)).isEqualTo("\"" + (before + 1) + "\"");
    var day1 = body(response).path("days").get(0).path("activities");
    assertThat(titles(day1)).containsExactly("A");
    assertThat(day1.get(0).path("startTime").asString()).isEqualTo("09:00");
    assertThat(day1.get(0).path("endTime").asString()).isEqualTo("10:00");
    assertThat(body(response).path("unscheduled").size()).isZero();
    assertThat(body(response).path("summary").path("activityCount").asInt()).isEqualTo(1);
    var list = body(call("GET", versions(trip), owner));
    assertThat(list.size()).isEqualTo(2);
    assertThat(list.get(0).path("number").asInt()).isEqualTo(2);
    assertThat(list.get(0).path("kind").asString()).isEqualTo("BEFORE_RESTORE");
    assertThat(list.get(0).path("activityCount").asInt()).isEqualTo(3);
    var destinations = body(call("GET", "/api/trips/" + trip, owner)).path("destinations");
    assertThat(destinations.size()).isEqualTo(1);
    assertThat(destinations.get(0).path("code").asString()).isEqualTo("HOI_AN");
    // Bản BEFORE_RESTORE giữ đúng A, B, C.
    var preview = body(call("GET", versions(trip) + "/2", owner));
    assertThat(titles(preview.path("days").get(0).path("activities"))).containsExactly("A", "B");
    assertThat(titles(preview.path("unscheduled"))).containsExactly("C");
  }

  @Test
  void previewShowsTheVersionWithoutChangingTheItinerary() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    addCustom(trip, owner, "A", 1, null);
    save(trip, owner, "{}");
    addCustom(trip, owner, "B", 2, null);
    save(trip, owner, "{}");
    addCustom(trip, owner, "C", 3, null);
    long before = revision(trip);

    var response = call("GET", versions(trip) + "/2", owner);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(etag(response)).isNull();
    var days = body(response).path("days");
    assertThat(titles(days.get(0).path("activities"))).containsExactly("A");
    assertThat(titles(days.get(1).path("activities"))).containsExactly("B");
    assertThat(days.get(2).path("activities").size()).isZero();
    assertThat(revision(trip)).isEqualTo(before);
    var current = body(call("GET", "/api/trips/" + trip + "/itinerary", owner));
    assertThat(titles(current.path("days").get(2).path("activities"))).containsExactly("C");
  }

  @Test
  void keepsOnlyTheFiftyNewestVersions() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    for (int n = 1; n <= 50; n++) {
      insertVersion(trip, n, EMPTY_SNAPSHOT);
    }

    var response = save(trip, owner, "{}");

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(body(response).path("number").asInt()).isEqualTo(51);
    assertThat(versionCount(trip)).isEqualTo(50);
    var list = body(call("GET", versions(trip), owner));
    assertThat(list.get(0).path("number").asInt()).isEqualTo(51);
    assertThat(list.get(49).path("number").asInt()).isEqualTo(2);
  }

  @Test
  void restoreAlsoTrimsToFifty() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    for (int n = 1; n <= 50; n++) {
      insertVersion(trip, n, EMPTY_SNAPSHOT);
    }

    assertThat(restore(trip, owner, 50).statusCode()).isEqualTo(200);

    assertThat(versionCount(trip)).isEqualTo(50);
    assertThat(body(call("GET", versions(trip), owner)).get(0).path("kind").asString())
        .isEqualTo("BEFORE_RESTORE");
  }

  @Test
  void activityOnADayTheTripNoLongerHasIsRestoredAsUnscheduled() {
    var owner = person();
    var trip =
        createTrip(owner, "{\"name\":\"Dài\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-05\"}");
    addCustom(trip, owner, "E", 5, "\"startTime\":\"10:00\",\"endTime\":\"11:00\"");
    save(trip, owner, "{}");
    var shrink =
        call(
            "PATCH",
            "/api/trips/" + trip,
            owner,
            "{\"name\":\"Dài\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}",
            ifMatch(trip));
    assertThat(shrink.statusCode()).as(shrink.body()).isEqualTo(200);
    call(
        "DELETE",
        "/api/trips/" + trip + "/itinerary/activities/" + onlyActivity(trip),
        owner,
        null,
        ifMatch(trip));

    var response = restore(trip, owner, 1);

    assertThat(response.statusCode()).isEqualTo(200);
    var unscheduled = body(response).path("unscheduled");
    assertThat(titles(unscheduled)).containsExactly("E");
    assertThat(unscheduled.get(0).path("startTime").isNull()).isTrue();
    assertThat(body(response).path("days").size()).isEqualTo(3);
  }

  private UUID onlyActivity(UUID trip) {
    return jdbc.queryForObject(
        "select id from itinerary_activities where trip_id = ?", UUID.class, trip);
  }

  @Test
  void unknownSchemaVersionIsRefusedWithoutSideEffects() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    insertVersion(trip, 1, "{\"schemaVersion\":2,\"days\":[]}");
    long before = revision(trip);

    var response = restore(trip, owner, 1);

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(code(response)).isEqualTo("VERSION_UNSUPPORTED");
    assertThat(versionCount(trip)).isEqualTo(1);
    assertThat(revision(trip)).isEqualTo(before);
    var preview = call("GET", versions(trip) + "/1", owner);
    assertThat(preview.statusCode()).isEqualTo(409);
    assertThat(code(preview)).isEqualTo("VERSION_UNSUPPORTED");
  }

  @Test
  void viewerReadsButCannotSaveOrRestore() {
    var owner = person();
    var viewer = person();
    var editor = person();
    var trip = createTrip(owner, THREE_DAYS);
    addMember(trip, viewer, "VIEWER");
    addMember(trip, editor, "EDITOR");
    var saved = save(trip, editor, "{}");
    assertThat(saved.statusCode()).isEqualTo(201);
    assertThat(body(saved).path("createdBy").path("role").asString()).isEqualTo("EDITOR");

    assertThat(call("GET", versions(trip), viewer).statusCode()).isEqualTo(200);
    assertThat(call("GET", versions(trip) + "/1", viewer).statusCode()).isEqualTo(200);
    var post = save(trip, viewer, "{}");
    assertThat(post.statusCode()).isEqualTo(403);
    assertThat(restore(trip, viewer, 1).statusCode()).isEqualTo(403);
    assertThat(call("GET", versions(trip), person()).statusCode()).isEqualTo(404);
    assertThat(versionCount(trip)).isEqualTo(1);
  }

  @Test
  void missingVersionIs404() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);

    var preview = call("GET", versions(trip) + "/99", owner);
    assertThat(preview.statusCode()).isEqualTo(404);
    assertThat(code(preview)).isEqualTo("VERSION_NOT_FOUND");
    var restore = restore(trip, owner, 99);
    assertThat(restore.statusCode()).isEqualTo(404);
    assertThat(code(restore)).isEqualTo("VERSION_NOT_FOUND");
  }

  @Test
  void staleRestoreDoesNotCreateABeforeRestoreVersion() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);
    save(trip, owner, "{}");
    long stale = revision(trip) - 1;

    var response =
        call("POST", versions(trip) + "/1/restore", owner, null, "\"" + stale + "\"");

    assertThat(response.statusCode()).isEqualTo(412);
    assertThat(code(response)).isEqualTo("STALE_REVISION");
    assertThat(versionCount(trip)).isEqualTo(1);
    assertThat(call("POST", versions(trip), owner, "{}").statusCode()).isEqualTo(428);
  }

  @Test
  void noteIsCheckedAndReadOnlyTripsCannotChange() {
    var owner = person();
    var trip = createTrip(owner, THREE_DAYS);

    var tooLong = save(trip, owner, "{\"note\":\"" + "x".repeat(201) + "\"}");
    assertThat(tooLong.statusCode()).isEqualTo(400);
    assertThat(code(tooLong)).isEqualTo("VALIDATION");
    assertThat(save(trip, owner, "{\"note\":\"" + "x".repeat(200) + "\"}").statusCode())
        .isEqualTo(201);
    assertThat(save(trip, owner, "[1]").statusCode()).isEqualTo(400);

    setStatus(trip, "COMPLETED");
    var saved = save(trip, owner, "{}");
    assertThat(saved.statusCode()).isEqualTo(409);
    assertThat(code(saved)).isEqualTo("TRIP_READ_ONLY");
    assertThat(restore(trip, owner, 1).statusCode()).isEqualTo(409);
    assertThat(call("GET", versions(trip), owner).statusCode()).isEqualTo(200);
  }
}
