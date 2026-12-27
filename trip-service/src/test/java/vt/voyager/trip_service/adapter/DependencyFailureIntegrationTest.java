package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import vt.voyager.trip_service.adapter.inbound.scheduler.PlaceSnapshotRefreshJob;

/** TC-016 (FR-016, NFR-003): phụ thuộc lỗi thì đọc vẫn được; job làm mới Place Snapshot. */
class DependencyFailureIntegrationTest extends ApiTestSupport {
  private static final Instant NOW = Instant.parse("2027-02-01T03:00:00Z");

  @Autowired PlaceSnapshotRefreshJob job;
  @Autowired OAuth2AuthorizedClientService clients;

  @BeforeEach
  void pinClock() {
    CLOCK.pin(NOW);
    // Activity của các lớp test khác coi như vừa làm mới, để job chỉ thấy dữ liệu của lớp này.
    jdbc.update(
        "update itinerary_activities set place_refreshed_at = ? where kind = 'PLACE'",
        Timestamp.from(NOW.plus(Duration.ofDays(3650))));
  }

  /** Tên vắng: user-service không trả được thì trường không có giá trị. */
  private static boolean noName(tools.jackson.databind.JsonNode member) {
    return member.path("displayName").isMissingNode() || member.path("displayName").isNull();
  }

  private void forgetServiceToken() {
    clients.removeAuthorizedClient("keycloak", "trip-service");
  }

  /** Place Activity ở Unscheduled, snapshot làm mới lúc {@code refreshedAt}. */
  private UUID placeActivity(UUID trip, UUID place, String name, Instant refreshedAt) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into itinerary_activities (id, trip_id, day_index, position, kind, place_id,
          place_name, place_refreshed_at)
        values (?, ?, null, (select count(*) from itinerary_activities where trip_id = ?
          and day_key = 0), 'PLACE', ?, ?, ?)
        """,
        id,
        trip,
        trip,
        place,
        name,
        Timestamp.from(refreshedAt));
    return id;
  }

  private String nameOf(UUID activity) {
    return jdbc.queryForObject(
        "select place_name from itinerary_activities where id = ?", String.class, activity);
  }

  private boolean missing(UUID activity) {
    return jdbc.queryForObject(
        "select place_missing from itinerary_activities where id = ?", Boolean.class, activity);
  }

  private Instant refreshedAt(UUID activity) {
    return jdbc.queryForObject(
            "select place_refreshed_at from itinerary_activities where id = ?",
            Timestamp.class,
            activity)
        .toInstant();
  }

  @Test
  void readsKeepWorkingWhenPlaceServiceFailsButPlaceWritesAreRefused() {
    var owner = person();
    var trip = createTrip(owner);
    var place = PLACES.addPlace("Chùa Cầu", 60, 15.8770, 108.3260);
    placeActivity(trip, place, "Chùa Cầu", NOW);
    PLACES.placeStatus = 500;

    var itinerary = call("GET", "/api/trips/" + trip + "/itinerary", owner);
    var add =
        call(
            "POST",
            "/api/trips/" + trip + "/itinerary/activities",
            owner,
            "{\"placeId\":\"" + place + "\"}",
            "\"" + revision(trip) + "\"");

    assertThat(itinerary.statusCode()).isEqualTo(200);
    assertThat(body(itinerary).path("unscheduled").get(0).path("place").path("name").asString())
        .isEqualTo("Chùa Cầu");
    assertThat(add.statusCode()).isEqualTo(503);
    assertThat(code(add)).isEqualTo("DEPENDENCY_UNAVAILABLE");
    assertThat(revision(trip)).isEqualTo(1);
  }

  @Test
  void membersKeepTheirRolesWhenNamesAreUnavailable() {
    var owner = person();
    var editor = person();
    var trip = createTrip(owner);
    addMember(trip, editor, "EDITOR");
    USERS.names.put(editor.id(), "Minh");

    // user-service không trả OWNER trong summaries: OWNER không có tên, vẫn có vai trò.
    var partial = body(call("GET", "/api/trips/" + trip, owner)).path("members");
    USERS.summariesStatus = 500;
    var failed = call("GET", "/api/trips/" + trip, owner);

    assertThat(noName(partial.get(0))).isTrue();
    assertThat(partial.get(0).path("role").asString()).isEqualTo("OWNER");
    assertThat(partial.get(1).path("displayName").asString()).isEqualTo("Minh");
    assertThat(failed.statusCode()).isEqualTo(200);
    for (var member : body(failed).path("members")) {
      assertThat(noName(member)).isTrue();
      assertThat(member.path("role").asString()).isNotEmpty();
    }
  }

  @Test
  void aBrokenTokenEndpointRefusesInvitationsButNotReads() {
    var owner = person();
    var friend = person();
    USERS.friends(owner.id(), Set.of(friend.id()), Set.of());
    USERS.names.put(owner.id(), "Lan");
    var trip = createTrip(owner);
    forgetServiceToken();
    TOKENS.status = 500;

    var invite =
        call(
            "POST",
            "/api/trips/" + trip + "/invitations",
            owner,
            "{\"userIds\":[\"" + friend.id() + "\"],\"role\":\"EDITOR\"}");
    var read = call("GET", "/api/trips/" + trip, owner);

    assertThat(invite.statusCode()).isEqualTo(503);
    assertThat(code(invite)).isEqualTo("DEPENDENCY_UNAVAILABLE");
    assertThat(read.statusCode()).isEqualTo(200);
    assertThat(noName(body(read).path("members").get(0))).isTrue();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from trip_invitations where trip_id = ?", Integer.class, trip))
        .isZero();
    TOKENS.status = 0;
    forgetServiceToken();
  }

  @Test
  void theJobRenamesPlacesAndMarksRemovedOnesWithoutTouchingRevisions() {
    var owner = person();
    var t1 = createTrip(owner);
    var t2 = createTrip(owner);
    var stale = NOW.minus(Duration.ofHours(25));
    var p1 = PLACES.addPlace("Làng Lô Lô Chải", 90, 23.3640, 105.3090);
    var p2 = UUID.randomUUID();
    var renamedA = placeActivity(t1, p1, "Lô Lô Chải", stale);
    var renamedB = placeActivity(t2, p1, "Lô Lô Chải", stale);
    var removed = placeActivity(t1, p2, "Cột cờ cũ", stale);
    var fresh = placeActivity(t2, UUID.randomUUID(), "Mới làm mới", NOW.minus(Duration.ofHours(23)));

    job.run();

    assertThat(nameOf(renamedA)).isEqualTo("Làng Lô Lô Chải");
    assertThat(nameOf(renamedB)).isEqualTo("Làng Lô Lô Chải");
    assertThat(missing(renamedA)).isFalse();
    assertThat(refreshedAt(renamedA)).isEqualTo(NOW);
    assertThat(nameOf(removed)).isEqualTo("Cột cờ cũ");
    assertThat(missing(removed)).isTrue();
    assertThat(refreshedAt(removed)).isEqualTo(NOW);
    assertThat(refreshedAt(fresh)).isEqualTo(NOW.minus(Duration.ofHours(23)));
    assertThat(PLACES.placeCalls.get()).isEqualTo(2);
    assertThat(revision(t1)).isEqualTo(1);
    assertThat(revision(t2)).isEqualTo(1);
    var view = body(call("GET", "/api/trips/" + t1 + "/itinerary", owner)).path("unscheduled");
    assertThat(view.get(0).path("place").path("name").asString()).isEqualTo("Làng Lô Lô Chải");
    assertThat(view.get(1).path("place").path("missing").asBoolean()).isTrue();
  }

  @Test
  void theJobTakesAtMostFiftyPlacesPerRun() {
    var owner = person();
    var trip = createTrip(owner);
    var activities = new ArrayList<UUID>();
    for (int i = 0; i < 60; i++) {
      activities.add(
          placeActivity(trip, UUID.randomUUID(), "Place " + i, NOW.minus(Duration.ofHours(30 + i))));
    }

    job.run();
    int first = PLACES.placeCalls.get();
    job.run();
    int second = PLACES.placeCalls.get() - first;
    job.run();
    int third = PLACES.placeCalls.get() - first - second;

    assertThat(List.of(first, second, third)).containsExactly(50, 10, 0);
    // Cũ nhất đi trước.
    assertThat(missing(activities.get(59))).isTrue();
  }

  @Test
  void theJobLeavesSnapshotsAloneWhenPlaceServiceFails() {
    var owner = person();
    var trip = createTrip(owner);
    var stale = NOW.minus(Duration.ofHours(25));
    var p1 = PLACES.addPlace("Tên mới", 60, 15.0, 108.0);
    var activity = placeActivity(trip, p1, "Tên cũ", stale);
    PLACES.placeStatus = 500;

    job.run();

    assertThat(PLACES.placeCalls.get()).isEqualTo(1);
    assertThat(nameOf(activity)).isEqualTo("Tên cũ");
    assertThat(missing(activity)).isFalse();
    assertThat(refreshedAt(activity)).isEqualTo(stale);
  }
}
