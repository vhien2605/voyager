package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** TC-003 của M16: ai xem được gì trong hồ sơ của người khác. */
class PublicProfileIntegrationTest extends ApiTestSupport {
  private static final String[] SUMMARY = {
    "userId", "username", "displayName", "avatar", "relationship", "following"
  };
  private static final String[] FULL = {
    "userId", "username", "displayName", "avatar", "relationship", "following",
    "bio", "location", "styles", "interests"
  };

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;

  private UUID owner;
  private UUID viewer;
  private String ownerToken;
  private String viewerToken;

  @BeforeEach
  void twoMembers() {
    owner = UUID.randomUUID();
    ownerToken = token(owner, KEY, List.of("USER"), 300);
    viewer = UUID.randomUUID();
    viewerToken = token(viewer, KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", ownerToken);
    call("GET", "/api/users/me", viewerToken);
    assertThat(
            send(
                    "PUT",
                    "/api/users/me",
                    ownerToken,
                    """
                    {"displayName":"Nguyễn Ánh","bio":"Thích biển","location":"Huế",
                     "phone":"+84901234567","birthDate":"1990-05-01","language":"vi",
                     "currency":"VND","version":0}""")
                .statusCode())
        .isEqualTo(200);
    send(
        "PUT",
        "/api/users/me/preferences",
        ownerToken,
        "{\"styles\":[\"FOOD\"],\"interests\":[\"BEACH\"],\"budgetMinor\":5,\"budgetCurrency\":\"VND\"}");
  }

  @Test
  void aMembersProfileIsFullForAnySignedInUser() {
    JsonNode seen = read(view(owner, viewerToken));

    assertThat(seen.propertyNames()).containsExactlyInAnyOrder(FULL);
    assertThat(seen.get("bio").asString()).isEqualTo("Thích biển");
    assertThat(seen.get("styles").toString()).isEqualTo("[\"FOOD\"]");
    assertThat(seen.get("relationship").asString()).isEqualTo("NONE");
    assertThat(seen.get("avatar").propertyNames()).containsExactlyInAnyOrder("url512", "url128");
  }

  @ParameterizedTest
  @ValueSource(strings = {"FRIENDS", "ONLY_ME"})
  void aClosedProfileShowsStrangersTheSummaryOnly(String visibility) {
    assertThat(visibility(visibility).statusCode()).isEqualTo(200);

    JsonNode seen = read(view(owner, viewerToken));

    assertThat(seen.propertyNames()).containsExactlyInAnyOrder(SUMMARY);
    assertThat(seen.get("displayName").asString()).isEqualTo("Nguyễn Ánh");
    JsonNode own = read(view(owner, ownerToken));
    assertThat(own.propertyNames()).as("chủ hồ sơ").containsExactlyInAnyOrder(FULL);
    assertThat(own.get("relationship").asString()).isEqualTo("SELF");
  }

  @ParameterizedTest
  @ValueSource(strings = {"MEMBERS", "FRIENDS", "ONLY_ME"})
  void privateDataNeverLeavesThroughAnyDoor(String visibility) {
    visibility(visibility);

    for (String token : List.of(ownerToken, viewerToken)) {
      for (var response : List.of(view(owner, token), viewByName(usernameOf(owner), token))) {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
            .doesNotContain("@example.test", "+84901234567", "1990-05-01", "udget", "email");
      }
    }
  }

  @Test
  void theUsernameOpensTheSameProfileWhateverTheCase() {
    String name = usernameOf(owner);

    assertThat(viewByName(name.toUpperCase(), viewerToken).body())
        .isEqualTo(view(owner, viewerToken).body());
  }

  @Test
  void anOldUsernameOpensNothing() {
    String old = usernameOf(owner);
    send("PUT", "/api/users/me/username", ownerToken, "{\"username\":\"moi" + suffix() + "\"}");

    assertThat(viewByName(old, viewerToken).statusCode()).isEqualTo(404);
  }

  @Test
  void aLockedAccountLooksExactlyLikeAMissingOne() {
    String name = usernameOf(owner);
    jdbc.update("update users set locked = true where user_id = ?", owner);

    var missing = view(UUID.randomUUID(), viewerToken);
    assertThat(missing.statusCode()).isEqualTo(404);
    for (var hidden : List.of(view(owner, viewerToken), viewByName(name, viewerToken))) {
      assertThat(hidden.statusCode()).isEqualTo(404);
      assertThat(withoutPath(hidden)).isEqualTo(withoutPath(missing));
    }
    assertThat(withoutPath(viewByName("khong ton tai", viewerToken))).isEqualTo(withoutPath(missing));

    jdbc.update("update users set locked = false where user_id = ?", owner);
    assertThat(view(owner, viewerToken).statusCode()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"FRIENDS", "ONLY_ME"})
  void aFriendSeesAsMuchAsTheLevelAllows(String visibility) {
    assertThat(
            send(
                    "POST",
                    "/api/users/me/friend-requests",
                    viewerToken,
                    "{\"userId\":\"" + owner + "\"}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            call("POST", "/api/users/me/friend-requests/" + viewer + "/accept", ownerToken)
                .statusCode())
        .isEqualTo(200);
    visibility(visibility);

    for (var response : List.of(view(owner, viewerToken), viewByName(usernameOf(owner), viewerToken))) {
      JsonNode seen = read(response);
      assertThat(seen.propertyNames())
          .containsExactlyInAnyOrder(visibility.equals("FRIENDS") ? FULL : SUMMARY);
      assertThat(seen.get("relationship").asString()).isEqualTo("FRIENDS");
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"MEMBERS", "FRIENDS", "ONLY_ME"})
  void blockedLockedAndMissingPeopleGiveTheSameAnswerAtEveryLevel(String visibility) {
    visibility(visibility);
    String name = usernameOf(owner);
    String missing = withoutPath(view(UUID.randomUUID(), viewerToken));
    var answers = new ArrayList<HttpResponse<String>>();

    assertThat(call("PUT", "/api/users/me/blocks/" + viewer, ownerToken).statusCode())
        .isEqualTo(204);
    answers.add(view(owner, viewerToken));
    answers.add(viewByName(name, viewerToken));
    call("DELETE", "/api/users/me/blocks/" + viewer, ownerToken);
    jdbc.update("update users set locked = true where user_id = ?", owner);
    answers.add(view(owner, viewerToken));
    answers.add(viewByName(name, viewerToken));
    jdbc.update("update users set locked = false where user_id = ?", owner);

    assertThat(answers).allSatisfy(answer -> {
      assertThat(answer.statusCode()).isEqualTo(404);
      assertThat(withoutPath(answer)).isEqualTo(missing);
    });
  }

  /** Mức riêng tư là giữa người với người, API cho AI đi theo quyền chia sẻ dữ liệu. */
  @Test
  void theAiAnswerIsTheSameAtEveryLevelAndSaysNothingAboutPeople() {
    var bodies = new ArrayList<String>();
    for (String level : List.of("MEMBERS", "FRIENDS", "ONLY_ME")) {
      visibility(level);
      var response =
          call("GET", "/api/ai/users/" + owner + "/profile", serviceToken("profile.ai.read"));
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body())
          .doesNotContain("username", "visibility", "relationship", "following", "friend");
      bodies.add(response.body().replaceAll("\"activity\":\\[[^\\]]*\\]", ""));
    }

    assertThat(bodies).containsOnly(bodies.getFirst());
  }

  @Test
  void aVisitorMustSignIn() {
    assertThat(view(owner, null).statusCode()).isEqualTo(401);
    assertThat(viewByName("ai_do", null).statusCode()).isEqualTo(401);
  }

  @Test
  void changingTheLevelIsRecordedOnceAndLeavesTheVersionAlone() {
    assertThat(visibility("FRIENDS").body())
        .contains("\"visibility\":\"FRIENDS\"", "\"version\":1");
    visibility("FRIENDS");

    assertThat(
            jdbc.queryForObject(
                "select count(*) from activity_entries"
                    + " where user_id = ? and type = 'VISIBILITY_CHANGED'",
                Integer.class,
                owner))
        .isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"PUBLIC\"", "\"members\"", "null"})
  void refusesAnUnknownLevel(String value) {
    var response =
        send("PUT", "/api/users/me/visibility", ownerToken, "{\"visibility\":" + value + "}");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("\"field\":\"visibility\"");
  }

  @Test
  void theAiAnswerDoesNotGainAnythingAboutPeople() {
    var response = call("GET", "/api/ai/users/" + owner + "/profile", serviceToken("profile.ai.read"));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .doesNotContain("username", "visibility", "relationship", "following", "friend");
  }

  private HttpResponse<String> view(UUID id, String token) {
    return call("GET", "/api/users/" + id, token);
  }

  private HttpResponse<String> viewByName(String name, String token) {
    return call("GET", "/api/users/by-username/" + name.replace(" ", "%20"), token);
  }

  private HttpResponse<String> visibility(String level) {
    return send(
        "PUT", "/api/users/me/visibility", ownerToken, "{\"visibility\":\"" + level + "\"}");
  }

  private JsonNode read(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body());
  }

  private String usernameOf(UUID user) {
    return jdbc.queryForObject(
        "select display from usernames where user_id = ? and held_until is null",
        String.class,
        user);
  }

  /** Chỉ đường dẫn người gọi vừa gõ được phép khác nhau. */
  private static String withoutPath(HttpResponse<String> response) {
    return response.body().replaceAll("\"instance\":\"[^\"]*\"", "");
  }

  private static String suffix() {
    return UUID.randomUUID().toString().substring(0, 8);
  }
}
