package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * TC-007: mời bạn bè, chấp nhận, huỷ, đổi vai trò, rời (FR-007, RULE-14, RULE-15). O có bạn F1,
 * F2; Block F3; U4 không phải bạn.
 */
class MembershipIntegrationTest extends ApiTestSupport {
  private final Person owner = person();
  private final Person f1 = person();
  private final Person f2 = person();
  private final Person f3 = person();
  private final Person u4 = person();

  private UUID planningTrip() {
    USERS.friends(owner.id(), Set.of(f1.id(), f2.id(), f3.id()), Set.of(f3.id()));
    var trip = createTrip(owner, "{\"name\":\"Hội An\"}");
    setStatus(trip, "PLANNING");
    return trip;
  }

  private HttpResponse<String> invite(UUID trip, String role, Person... people) {
    var ids = new ArrayList<String>();
    for (Person p : people) {
      ids.add("\"" + p.id() + "\"");
    }
    return call(
        "POST",
        "/api/trips/" + trip + "/invitations",
        owner,
        "{\"userIds\":" + ids + ",\"role\":\"" + role + "\"}");
  }

  private List<String> ids(JsonNode array, String field) {
    var list = new ArrayList<String>();
    array.forEach(n -> list.add(n.path(field).asString()));
    return list;
  }

  private int rows(String table, UUID trip) {
    return jdbc.queryForObject(
        "select count(*) from " + table + " where trip_id = ?", Integer.class, trip);
  }

  private String pendingOf(Person who) {
    var mine = body(call("GET", "/api/trip-invitations", who));
    return mine.size() == 0 ? null : mine.get(0).path("id").asString();
  }

  @Test
  void ownerInvitesAFriendWhoAcceptsAndThenLeaves() {
    var trip = planningTrip();
    USERS.names.put(owner.id(), "Lan");
    USERS.names.put(f1.id(), "Minh");

    var invited = invite(trip, "EDITOR", f1);

    assertThat(invited.statusCode()).as(invited.body()).isEqualTo(201);
    var invitation = body(invited).get(0);
    assertThat(invitation.path("userId").asString()).isEqualTo(f1.id().toString());
    assertThat(invitation.path("role").asString()).isEqualTo("EDITOR");
    assertThat(invitation.path("status").asString()).isEqualTo("PENDING");
    assertThat(invitation.path("invitee").path("displayName").asString()).isEqualTo("Minh");
    // Chưa chấp nhận: F1 vẫn là người ngoài.
    assertThat(call("GET", "/api/trips/" + trip, f1).statusCode()).isEqualTo(404);
    var ownerView = body(call("GET", "/api/trips/" + trip, owner));
    assertThat(ids(ownerView.path("pendingInvitations"), "userId"))
        .containsExactly(f1.id().toString());

    var mine = body(call("GET", "/api/trip-invitations", f1));
    assertThat(mine.size()).isEqualTo(1);
    assertThat(mine.get(0).path("trip").path("name").asString()).isEqualTo("Hội An");
    assertThat(mine.get(0).path("trip").path("id").asString()).isEqualTo(trip.toString());
    assertThat(mine.get(0).path("owner").path("userId").asString())
        .isEqualTo(owner.id().toString());
    assertThat(mine.get(0).path("owner").path("displayName").asString()).isEqualTo("Lan");
    assertThat(mine.get(0).path("role").asString()).isEqualTo("EDITOR");

    var accepted =
        call("POST", "/api/trip-invitations/" + mine.get(0).path("id").asString() + "/accept", f1);

    assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(200);
    assertThat(body(accepted).path("myRole").asString()).isEqualTo("EDITOR");
    var view = body(call("GET", "/api/trips/" + trip, f1));
    assertThat(view.path("myRole").asString()).isEqualTo("EDITOR");
    assertThat(view.has("pendingInvitations")).isFalse();
    var members = view.path("members");
    assertThat(ids(members, "userId")).containsExactly(owner.id().toString(), f1.id().toString());
    assertThat(members.get(0).path("displayName").asString()).isEqualTo("Lan");
    assertThat(members.get(1).path("avatarUrl").asString()).isEqualTo("https://cdn/a128.jpg");
    assertThat(body(call("GET", "/api/trip-invitations", f1)).size()).isZero();

    var left = call("DELETE", "/api/trips/" + trip + "/members/" + f1.id(), f1);

    assertThat(left.statusCode()).isEqualTo(204);
    assertThat(call("GET", "/api/trips/" + trip, f1).statusCode()).isEqualTo(404);
  }

  @Test
  void onlyFriendsWithoutBlockCanBeInvitedAndNothingIsCreatedOnError() {
    var trip = planningTrip();

    var blocked = invite(trip, "EDITOR", f1, f3);
    assertThat(blocked.statusCode()).isEqualTo(422);
    assertThat(code(blocked)).isEqualTo("NOT_INVITABLE");
    assertThat(ids(body(blocked).path("userIds"), "x")).hasSize(1);
    assertThat(body(blocked).path("userIds").get(0).asString()).isEqualTo(f3.id().toString());
    var stranger = invite(trip, "VIEWER", u4);
    assertThat(stranger.statusCode()).isEqualTo(422);
    assertThat(code(stranger)).isEqualTo("NOT_INVITABLE");
    assertThat(rows("trip_invitations", trip)).isZero();

    assertThat(invite(trip, "EDITOR", f1).statusCode()).isEqualTo(201);
    var again = invite(trip, "VIEWER", f1);
    assertThat(again.statusCode()).isEqualTo(422);
    assertThat(code(again)).isEqualTo("ALREADY_MEMBER");
    assertThat(rows("trip_invitations", trip)).isEqualTo(1);
  }

  @Test
  void requestsToUserServiceCarryOneServiceToken() {
    var trip = planningTrip();
    USERS.names.put(owner.id(), "Lan");
    int before = TOKENS.calls.get();

    assertThat(call("GET", "/api/trips/" + trip + "/invitable-friends", owner).statusCode())
        .isEqualTo(200);
    invite(trip, "EDITOR", f1);
    call("GET", "/api/trips/" + trip, owner);

    assertThat(USERS.authorizations).isNotEmpty();
    assertThat(USERS.authorizations).allMatch(h -> h.equals("Bearer " + TOKENS.current()));
    assertThat(TOKENS.calls.get() - before).isLessThanOrEqualTo(1);
  }

  @Test
  void invitableFriendsExcludeBlockedMembersAndPending() {
    var trip = planningTrip();
    USERS.names.put(f2.id(), "Hà");
    invite(trip, "EDITOR", f1);

    var response = call("GET", "/api/trips/" + trip + "/invitable-friends", owner);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(ids(body(response), "userId")).containsExactly(f2.id().toString());
    assertThat(body(response).get(0).path("displayName").asString()).isEqualTo("Hà");
    USERS.circleStatus = 500;
    assertThat(call("GET", "/api/trips/" + trip + "/invitable-friends", owner).statusCode())
        .isEqualTo(503);
    var failed = invite(trip, "EDITOR", f2);
    assertThat(failed.statusCode()).isEqualTo(503);
    assertThat(code(failed)).isEqualTo("DEPENDENCY_UNAVAILABLE");
  }

  @Test
  void cancelledInvitationCannotBeAccepted() {
    var trip = planningTrip();
    var invitation = body(invite(trip, "VIEWER", f2)).get(0).path("id").asString();

    var cancelled = call("DELETE", "/api/trips/" + trip + "/invitations/" + invitation, owner);
    assertThat(cancelled.statusCode()).isEqualTo(204);
    var accept = call("POST", "/api/trip-invitations/" + invitation + "/accept", f2);

    assertThat(accept.statusCode()).isEqualTo(409);
    assertThat(code(accept)).isEqualTo("INVITATION_NOT_PENDING");
    var twice = call("DELETE", "/api/trips/" + trip + "/invitations/" + invitation, owner);
    assertThat(twice.statusCode()).isEqualTo(409);
    var unknown = call("DELETE", "/api/trips/" + trip + "/invitations/" + UUID.randomUUID(), owner);
    assertThat(unknown.statusCode()).isEqualTo(404);
    assertThat(code(unknown)).isEqualTo("INVITATION_NOT_FOUND");
    assertThat(pendingOf(f2)).isNull();
  }

  @Test
  void declineAndForeignInvitations() {
    var trip = planningTrip();
    var invitation = body(invite(trip, "VIEWER", f2)).get(0).path("id").asString();

    var foreign = call("POST", "/api/trip-invitations/" + invitation + "/accept", f1);
    assertThat(foreign.statusCode()).isEqualTo(404);
    assertThat(code(foreign)).isEqualTo("INVITATION_NOT_FOUND");
    assertThat(call("POST", "/api/trip-invitations/" + invitation + "/decline", f1).statusCode())
        .isEqualTo(404);

    var declined = call("POST", "/api/trip-invitations/" + invitation + "/decline", f2);
    assertThat(declined.statusCode()).isEqualTo(204);
    assertThat(call("POST", "/api/trip-invitations/" + invitation + "/decline", f2).statusCode())
        .isEqualTo(409);
    assertThat(call("GET", "/api/trips/" + trip, f2).statusCode()).isEqualTo(404);
    // Từ chối rồi mời lại được.
    assertThat(invite(trip, "VIEWER", f2).statusCode()).isEqualTo(201);
  }

  @Test
  void membersPlusPendingInvitationsAreLimitedToTwenty() {
    var trip = planningTrip();
    for (int i = 0; i < 18; i++) {
      addMember(trip, person(), "VIEWER");
    }
    assertThat(invite(trip, "EDITOR", f1).statusCode()).isEqualTo(201);

    var full = invite(trip, "EDITOR", f2);

    assertThat(full.statusCode()).isEqualTo(422);
    assertThat(code(full)).isEqualTo("LIMIT_EXCEEDED");
    assertThat(rows("trip_invitations", trip)).isEqualTo(1);
  }

  @Test
  void twoConcurrentAcceptsForTheLastPlace() throws Exception {
    var trip = planningTrip();
    for (int i = 0; i < 18; i++) {
      addMember(trip, person(), "VIEWER");
    }
    // Hai lời mời chờ khi còn một chỗ (dữ liệu cũ, trước khi có giới hạn).
    for (Person p : List.of(f1, f2)) {
      jdbc.update(
          """
          insert into trip_invitations (id, trip_id, user_id, role, status, invited_by, created_at)
          values (?, ?, ?, 'VIEWER', 'PENDING', ?, now())
          """,
          UUID.randomUUID(),
          trip,
          p.id(),
          owner.id());
    }
    var first = pendingOf(f1);
    var second = pendingOf(f2);

    List<Callable<Integer>> accepts =
        List.of(
            () -> call("POST", "/api/trip-invitations/" + first + "/accept", f1).statusCode(),
            () -> call("POST", "/api/trip-invitations/" + second + "/accept", f2).statusCode());
    var statuses = new ArrayList<Integer>();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      for (var f : pool.invokeAll(accepts)) {
        statuses.add(f.get());
      }
    }

    assertThat(statuses).containsExactlyInAnyOrder(200, 422);
    assertThat(rows("trip_members", trip)).isEqualTo(20);
  }

  @Test
  void deletedTripTakesItsInvitationsAway() {
    var trip = planningTrip();
    setStatus(trip, "DRAFT");
    var invitation = body(invite(trip, "VIEWER", f2)).get(0).path("id").asString();

    assertThat(call("DELETE", "/api/trips/" + trip, owner, null, "\"" + revision(trip) + "\"").statusCode())
        .isEqualTo(204);

    assertThat(body(call("GET", "/api/trip-invitations", f2)).size()).isZero();
    var accept = call("POST", "/api/trip-invitations/" + invitation + "/accept", f2);
    assertThat(accept.statusCode()).isEqualTo(404);
  }

  @Test
  void readOnlyTripsTakeNoInvitations() {
    var trip = planningTrip();
    setStatus(trip, "COMPLETED");

    var response = invite(trip, "EDITOR", f1);

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(code(response)).isEqualTo("TRIP_READ_ONLY");
  }

  @Test
  void ownerChangesRolesAndRemovesMembers() {
    var trip = planningTrip();
    addMember(trip, f1, "EDITOR");
    var path = "/api/trips/" + trip + "/members/";

    var changed = call("PATCH", path + f1.id(), owner, "{\"role\":\"VIEWER\"}");

    assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
    assertThat(ids(body(changed), "role")).containsExactly("OWNER", "VIEWER");
    var edit =
        call(
            "PATCH",
            "/api/trips/" + trip,
            f1,
            "{\"name\":\"Đổi tên\"}",
            "\"" + revision(trip) + "\"");
    assertThat(edit.statusCode()).isEqualTo(403);

    var fixed = call("PATCH", path + owner.id(), owner, "{\"role\":\"VIEWER\"}");
    assertThat(fixed.statusCode()).isEqualTo(409);
    assertThat(code(fixed)).isEqualTo("OWNER_ROLE_FIXED");
    var missing = call("PATCH", path + u4.id(), owner, "{\"role\":\"VIEWER\"}");
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(code(missing)).isEqualTo("MEMBER_NOT_FOUND");
    assertThat(call("PATCH", path + f1.id(), owner, "{\"role\":\"OWNER\"}").statusCode())
        .isEqualTo(400);
    assertThat(call("PATCH", path + f1.id(), owner, "{}").statusCode()).isEqualTo(400);

    var leave = call("DELETE", path + owner.id(), owner);
    assertThat(leave.statusCode()).isEqualTo(409);
    assertThat(code(leave)).isEqualTo("OWNER_CANNOT_LEAVE");
    assertThat(call("DELETE", path + u4.id(), owner).statusCode()).isEqualTo(404);
    assertThat(call("DELETE", path + f1.id(), owner).statusCode()).isEqualTo(204);
    assertThat(call("GET", "/api/trips/" + trip, f1).statusCode()).isEqualTo(404);
  }

  @Test
  void invitationRequestIsValidated() {
    var trip = planningTrip();
    var path = "/api/trips/" + trip + "/invitations";

    assertThat(call("POST", path, owner, "{\"userIds\":[],\"role\":\"EDITOR\"}").statusCode())
        .isEqualTo(400);
    assertThat(
            call("POST", path, owner, "{\"userIds\":[\"" + f1.id() + "\"],\"role\":\"OWNER\"}")
                .statusCode())
        .isEqualTo(400);
    var many = new ArrayList<String>();
    for (int i = 0; i < 21; i++) {
      many.add("\"" + UUID.randomUUID() + "\"");
    }
    assertThat(
            call("POST", path, owner, "{\"userIds\":" + many + ",\"role\":\"EDITOR\"}")
                .statusCode())
        .isEqualTo(400);
    assertThat(call("POST", path, owner, "{\"role\":\"EDITOR\"}").statusCode()).isEqualTo(400);
  }

  @Test
  void namesAreLeftOutWhenUserServiceFails() {
    var trip = planningTrip();
    USERS.summariesStatus = 500;

    var response = call("GET", "/api/trips/" + trip, owner);

    assertThat(response.statusCode()).isEqualTo(200);
    var member = body(response).path("members").get(0);
    assertThat(member.path("role").asString()).isEqualTo("OWNER");
    assertThat(member.path("displayName").isNull()).isTrue();
  }
}
