package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-021 (FR-017): sao chép Trip và ảnh bìa. */
class CopyTripIntegrationTest extends ApiTestSupport {
  private static final String PHOTO =
      """
      {"thumbnailUrl":"https://cdn/%s-t.jpg","displayUrl":"https://cdn/%s-d.jpg","author":"A",
       "license":"CC BY 4.0","licenseUrl":null,"sourceUrl":"https://commons/%s"}""";

  private void add(UUID trip, Person who, String body) {
    var response =
        call(
            "POST",
            "/api/trips/" + trip + "/itinerary/activities",
            who,
            body,
            "\"" + revision(trip) + "\"");
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
  }

  /** Place Activity ghi thẳng vào DB với ảnh tuỳ chọn; {@code day} null là Unscheduled. */
  private void placeActivity(UUID trip, Integer day, String name, String photo) {
    jdbc.update(
        """
        insert into itinerary_activities (id, trip_id, day_index, position, kind, place_id,
          place_name, place_photo, place_refreshed_at)
        values (?, ?, ?, (select count(*) from itinerary_activities where trip_id = ?
          and day_key = coalesce(?, 0)), 'PLACE', ?, ?, cast(? as jsonb), now())
        """,
        UUID.randomUUID(),
        trip,
        day,
        trip,
        day,
        UUID.randomUUID(),
        name,
        photo == null ? null : PHOTO.formatted(photo, photo, photo));
  }

  /** Các Activity theo thứ tự hiển thị: ngày rồi Unscheduled. */
  private List<String> activities(UUID trip, Person who) {
    var view = body(call("GET", "/api/trips/" + trip + "/itinerary", who));
    var rows = new ArrayList<String>();
    for (JsonNode day : view.path("days")) {
      for (JsonNode a : day.path("activities")) {
        rows.add(row(day.path("dayIndex").asInt(), a));
      }
    }
    for (JsonNode a : view.path("unscheduled")) {
      rows.add(row(0, a));
    }
    return rows;
  }

  private static String row(int day, JsonNode a) {
    return day
        + "|"
        + a.path("title").asString()
        + "|"
        + a.path("startTime").asString("")
        + "|"
        + a.path("endTime").asString("")
        + "|"
        + a.path("note").asString("")
        + "|"
        + a.path("place").path("placeId").asString("");
  }

  @Test
  void anEditorCopiesACompletedTripAsANewDraftOwnedByThem() {
    var owner = person();
    var editor = person();
    var place = PLACES.addPlace("Chùa Cầu", 60, 15.8770, 108.3260);
    var trip =
        createTrip(
            owner,
            """
            {"name":"Hội An 2 ngày","startDate":"2027-03-01","endDate":"2027-03-02",
             "travelers":3,"budgetVnd":5000000,"goals":["CULTURE"],
             "destinations":[{"kind":"DESTINATION","code":"HOI_AN"},
                             {"kind":"PROVINCE","code":"DA_NANG"}]}""");
    addMember(trip, editor, "EDITOR");
    add(trip, owner, "{\"placeId\":\"" + place + "\",\"dayIndex\":1}");
    add(trip, owner, "{\"title\":\"Ăn trưa\",\"dayIndex\":1,\"startTime\":\"12:00\",\"endTime\":\"13:00\"}");
    add(trip, owner, "{\"title\":\"Chợ đêm\",\"dayIndex\":2,\"note\":\"mang tiền mặt\"}");
    add(trip, owner, "{\"title\":\"Cà phê\",\"dayIndex\":2}");
    add(trip, owner, "{\"title\":\"Để sau\"}");
    setStatus(trip, "COMPLETED");
    long revision = revision(trip);
    var before = activities(trip, owner);

    var response = call("POST", "/api/trips/" + trip + "/copy", editor);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var copy = body(response);
    var copyId = UUID.fromString(copy.path("id").asString());
    assertThat(copyId).isNotEqualTo(trip);
    assertThat(response.headers().firstValue("Location")).hasValue("/api/trips/" + copyId);
    assertThat(etag(response)).isEqualTo("\"1\"");
    assertThat(copy.path("name").asString()).isEqualTo("Hội An 2 ngày (bản sao)");
    assertThat(copy.path("status").asString()).isEqualTo("DRAFT");
    assertThat(copy.path("revision").asLong()).isEqualTo(1);
    assertThat(copy.path("myRole").asString()).isEqualTo("OWNER");
    assertThat(copy.path("members").size()).isEqualTo(1);
    assertThat(copy.path("members").get(0).path("userId").asString())
        .isEqualTo(editor.id().toString());
    assertThat(copy.path("startDate").asString()).isEqualTo("2027-03-01");
    assertThat(copy.path("travelers").asInt()).isEqualTo(3);
    assertThat(copy.path("budgetVnd").asLong()).isEqualTo(5000000);
    assertThat(copy.path("goals").toString()).isEqualTo("[\"CULTURE\"]");
    assertThat(copy.path("destinations").size()).isEqualTo(2);
    assertThat(copy.path("destinations").get(1).path("name").asString()).isEqualTo("Đà Nẵng");
    assertThat(copy.path("activityCount").asInt()).isEqualTo(5);

    assertThat(activities(copyId, editor)).isEqualTo(before).hasSize(5);
    assertThat(
            jdbc.queryForList(
                "select id from itinerary_activities where trip_id = ? intersect "
                    + "select id from itinerary_activities where trip_id = ?",
                trip,
                copyId))
        .isEmpty();
    // Bản gốc không đổi.
    assertThat(revision(trip)).isEqualTo(revision);
    assertThat(activities(trip, owner)).isEqualTo(before);
    assertThat(call("GET", "/api/trips/" + copyId, owner).statusCode()).isEqualTo(404);
  }

  @Test
  void aLongNameIsCutSoTheCopyFitsIn120Characters() {
    var owner = person();
    String name = "Đ".repeat(118);
    var trip = createTrip(owner, "{\"name\":\"" + name + "\"}");

    var copy = body(call("POST", "/api/trips/" + trip + "/copy", owner));

    String copied = copy.path("name").asString();
    assertThat(copied.codePointCount(0, copied.length())).isEqualTo(120);
    assertThat(copied).isEqualTo("Đ".repeat(110) + " (bản sao)");
  }

  @Test
  void outsidersCannotCopy() {
    var owner = person();
    var trip = createTrip(owner);

    var outsider = call("POST", "/api/trips/" + trip + "/copy", person());
    var anonymous = call("POST", "/api/trips/" + trip + "/copy", null);

    assertThat(outsider.statusCode()).isEqualTo(404);
    assertThat(code(outsider)).isEqualTo("TRIP_NOT_FOUND");
    assertThat(anonymous.statusCode()).isEqualTo(401);
    assertThat(countTripsOf(owner)).isEqualTo(1);
  }

  @Test
  void theCoverIsTheFirstPlacePhotoByDayWithUnscheduledLast() {
    var owner = person();
    var trip =
        createTrip(owner, "{\"name\":\"Bìa\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-02\"}");
    placeActivity(trip, null, "Để sau", "y");
    placeActivity(trip, 1, "Không ảnh", null);
    placeActivity(trip, 2, "Có ảnh", "x");

    var detail = body(call("GET", "/api/trips/" + trip, owner));
    var card = body(call("GET", "/api/trips?tab=ALL", owner)).path("items").get(0);
    var copy = body(call("POST", "/api/trips/" + trip + "/copy", owner));

    for (JsonNode node : List.of(detail, card, copy)) {
      assertThat(node.path("cover").path("thumbnailUrl").asString()).isEqualTo("https://cdn/x-t.jpg");
    }
    assertThat(detail.path("cover").path("author").asString()).isEqualTo("A");
    assertThat(detail.path("cover").path("sourceUrl").asString()).isEqualTo("https://commons/x");
  }

  @Test
  void aTripWithoutPhotosHasNoCover() {
    var owner = person();
    var trip = createTrip(owner);
    addActivity(trip, null);

    var detail = body(call("GET", "/api/trips/" + trip, owner));
    var copy = body(call("POST", "/api/trips/" + trip + "/copy", owner));

    assertThat(detail.path("cover").isNull()).isTrue();
    assertThat(copy.path("cover").isNull()).isTrue();
  }
}
