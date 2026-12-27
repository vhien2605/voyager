package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * TC-008: mỗi endpoint của Trip × năm vai (OWNER O, EDITOR E, VIEWER V, người ngoài X, người có lời
 * mời chờ P). Bảng kỳ vọng viết tay từ RULE-02. Sau mỗi 403 hoặc 404, Revision và số dòng không
 * đổi.
 */
class AuthorizationMatrixIntegrationTest extends ApiTestSupport {
  enum Role {
    O,
    E,
    V,
    X,
    P
  }

  /** Một Trip DRAFT với đủ năm vai, một Activity, một phiên bản và một lời mời chờ. */
  record Fixture(
      UUID trip, Map<Role, Person> people, Person friend, UUID activity, UUID invitation) {}

  /** Request hợp lệ của một endpoint, gửi bằng JWT của {@code caller}. */
  interface Endpoint extends BiFunction<Fixture, Person, HttpResponse<String>> {}

  private static final String TABLES =
      "trip_members,trip_invitations,trip_destinations,itinerary_activities,itinerary_versions";

  private static final Map<String, Map<Role, Integer>> EXPECTED = expected();

  /** RULE-02, viết tay. X và P luôn 404. */
  private static Map<String, Map<Role, Integer>> expected() {
    var table = new java.util.LinkedHashMap<String, Map<Role, Integer>>();
    table.put("GET trip", Map.of(Role.O, 200, Role.E, 200, Role.V, 200));
    table.put("PATCH trip", Map.of(Role.O, 200, Role.E, 200, Role.V, 403));
    table.put("DELETE trip", Map.of(Role.O, 204, Role.E, 403, Role.V, 403));
    table.put("POST status", Map.of(Role.O, 200, Role.E, 403, Role.V, 403));
    table.put("PUT destinations", Map.of(Role.O, 200, Role.E, 200, Role.V, 403));
    table.put("GET itinerary", Map.of(Role.O, 200, Role.E, 200, Role.V, 200));
    table.put("POST activity", Map.of(Role.O, 201, Role.E, 201, Role.V, 403));
    table.put("PATCH activity", Map.of(Role.O, 200, Role.E, 200, Role.V, 403));
    table.put("DELETE activity", Map.of(Role.O, 200, Role.E, 200, Role.V, 403));
    table.put("GET versions", Map.of(Role.O, 200, Role.E, 200, Role.V, 200));
    table.put("POST version", Map.of(Role.O, 201, Role.E, 201, Role.V, 403));
    table.put("GET version", Map.of(Role.O, 200, Role.E, 200, Role.V, 200));
    table.put("POST restore", Map.of(Role.O, 200, Role.E, 200, Role.V, 403));
    table.put("GET invitable-friends", Map.of(Role.O, 200, Role.E, 403, Role.V, 403));
    table.put("POST invitations", Map.of(Role.O, 201, Role.E, 403, Role.V, 403));
    table.put("DELETE invitation", Map.of(Role.O, 204, Role.E, 403, Role.V, 403));
    table.put("PATCH member", Map.of(Role.O, 200, Role.E, 403, Role.V, 403));
    table.put("DELETE other member", Map.of(Role.O, 204, Role.E, 403, Role.V, 403));
    table.put("DELETE self (leave)", Map.of(Role.O, 409, Role.E, 204, Role.V, 204));
    table.put("POST copy", Map.of(Role.O, 201, Role.E, 201, Role.V, 201));
    return table;
  }

  private Endpoint endpoint(String name) {
    return switch (name) {
      case "GET trip" -> (f, who) -> call("GET", trip(f), who);
      case "PATCH trip" -> (f, who) -> call("PATCH", trip(f), who, "{\"name\":\"Mới\"}", rev(f));
      case "DELETE trip" -> (f, who) -> call("DELETE", trip(f), who, null, rev(f));
      case "POST status" ->
          (f, who) -> call("POST", trip(f) + "/status", who, "{\"target\":\"PLANNING\"}", rev(f));
      case "PUT destinations" ->
          (f, who) ->
              call("PUT", trip(f) + "/destinations", who, "{\"destinations\":[]}", rev(f));
      case "GET itinerary" -> (f, who) -> call("GET", trip(f) + "/itinerary", who);
      case "POST activity" ->
          (f, who) ->
              call("POST", trip(f) + "/itinerary/activities", who, "{\"title\":\"Đi bộ\"}", rev(f));
      case "PATCH activity" ->
          (f, who) ->
              call(
                  "PATCH",
                  trip(f) + "/itinerary/activities/" + f.activity(),
                  who,
                  "{\"note\":\"x\"}",
                  rev(f));
      case "DELETE activity" ->
          (f, who) ->
              call("DELETE", trip(f) + "/itinerary/activities/" + f.activity(), who, null, rev(f));
      case "GET versions" -> (f, who) -> call("GET", trip(f) + "/itinerary/versions", who);
      case "POST version" ->
          (f, who) -> call("POST", trip(f) + "/itinerary/versions", who, "{}", rev(f));
      case "GET version" -> (f, who) -> call("GET", trip(f) + "/itinerary/versions/1", who);
      case "POST restore" ->
          (f, who) -> call("POST", trip(f) + "/itinerary/versions/1/restore", who, null, rev(f));
      case "GET invitable-friends" -> (f, who) -> call("GET", trip(f) + "/invitable-friends", who);
      case "POST invitations" ->
          (f, who) ->
              call(
                  "POST",
                  trip(f) + "/invitations",
                  who,
                  "{\"userIds\":[\"" + f.friend().id() + "\"],\"role\":\"VIEWER\"}");
      case "DELETE invitation" ->
          (f, who) -> call("DELETE", trip(f) + "/invitations/" + f.invitation(), who);
      case "PATCH member" ->
          (f, who) ->
              call(
                  "PATCH",
                  trip(f) + "/members/" + f.people().get(Role.V).id(),
                  who,
                  "{\"role\":\"EDITOR\"}");
      case "DELETE other member" ->
          (f, who) ->
              call(
                  "DELETE",
                  trip(f) + "/members/" + f.people().get(who == f.people().get(Role.V) ? Role.E : Role.V).id(),
                  who);
      case "DELETE self (leave)" ->
          (f, who) -> call("DELETE", trip(f) + "/members/" + who.id(), who);
      case "POST copy" -> (f, who) -> call("POST", trip(f) + "/copy", who);
      default -> throw new IllegalArgumentException(name);
    };
  }

  static Stream<Arguments> cases() {
    var cases = new ArrayList<Arguments>();
    for (String name : EXPECTED.keySet()) {
      for (Role role : Role.values()) {
        cases.add(Arguments.of(name, role));
      }
    }
    return cases.stream();
  }

  private static String trip(Fixture f) {
    return "/api/trips/" + f.trip();
  }

  private String rev(Fixture f) {
    return "\"" + revision(f.trip()) + "\"";
  }

  private Fixture fixture() {
    var people = new java.util.EnumMap<Role, Person>(Role.class);
    for (Role role : Role.values()) {
      people.put(role, person());
    }
    var friend = person();
    USERS.friends(people.get(Role.O).id(), Set.of(friend.id()), Set.of());
    var trip =
        createTrip(
            people.get(Role.O),
            "{\"name\":\"Ma trận\",\"destinations\":[{\"kind\":\"DESTINATION\",\"code\":\"HOI_AN\"}]}");
    addMember(trip, people.get(Role.E), "EDITOR");
    addMember(trip, people.get(Role.V), "VIEWER");
    addActivity(trip, null);
    var activity =
        jdbc.queryForObject(
            "select id from itinerary_activities where trip_id = ?", UUID.class, trip);
    jdbc.update(
        """
        insert into itinerary_versions (trip_id, number, kind, created_by, created_at,
          activity_count, snapshot)
        values (?, 1, 'MANUAL', ?, now(), 0,
          '{"schemaVersion":1,"destinations":[],"activities":[]}'::jsonb)
        """,
        trip,
        people.get(Role.O).id());
    var invitation = UUID.randomUUID();
    jdbc.update(
        """
        insert into trip_invitations (id, trip_id, user_id, role, status, invited_by, created_at)
        values (?, ?, ?, 'EDITOR', 'PENDING', ?, now())
        """,
        invitation,
        trip,
        people.get(Role.P).id(),
        people.get(Role.O).id());
    return new Fixture(trip, people, friend, activity, invitation);
  }

  private List<Integer> counts(UUID trip) {
    var counts = new ArrayList<Integer>();
    for (String table : TABLES.split(",")) {
      counts.add(
          jdbc.queryForObject(
              "select count(*) from " + table + " where trip_id = ?", Integer.class, trip));
    }
    return counts;
  }

  @ParameterizedTest(name = "{0} as {1}")
  @MethodSource("cases")
  void followsRule02(String name, Role role) {
    var f = fixture();
    long revision = revision(f.trip());
    var before = counts(f.trip());

    var response = endpoint(name).apply(f, f.people().get(role));

    int expected = EXPECTED.get(name).getOrDefault(role, 404);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(expected);
    if (expected == 404) {
      assertThat(code(response)).isEqualTo("TRIP_NOT_FOUND");
    }
    if (expected == 403) {
      assertThat(code(response)).isEqualTo("FORBIDDEN");
    }
    if (expected == 403 || expected == 404) {
      assertThat(revision(f.trip())).isEqualTo(revision);
      assertThat(counts(f.trip())).isEqualTo(before);
    }
  }
}
