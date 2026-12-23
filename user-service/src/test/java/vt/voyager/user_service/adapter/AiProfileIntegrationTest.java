package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.GenericContainer;

/** TC-011: consent và API hồ sơ cho AI. */
class AiProfileIntegrationTest extends ApiTestSupport {

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  private final String ai = serviceToken("profile.ai.read");
  private UUID user;
  private String token;

  @BeforeEach
  void createProfileWithData() {
    user = UUID.randomUUID();
    token = token(user, KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", token);
    send(
        "PUT",
        "/api/users/me",
        token,
        "{\"displayName\":\"An\",\"bio\":\"Thích biển\",\"phone\":\"+84901234567\","
            + "\"birthDate\":\"1990-05-01\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":0}");
    send(
        "PUT",
        "/api/users/me/preferences",
        token,
        "{\"styles\":[\"NATURE\"],\"interests\":[\"BEACH\"],\"budgetMinor\":5000000,"
            + "\"budgetCurrency\":\"VND\"}");
  }

  private String read() {
    var response = call("GET", "/api/ai/users/" + user + "/profile", ai);
    assertThat(response.statusCode()).isEqualTo(200);
    return response.body();
  }

  private int setConsent(String group, String body) {
    return send("PUT", "/api/users/me/consents/" + group, token, body).statusCode();
  }

  @Test
  void returnsEveryGrantedGroupButNeverContactData() {
    assertThat(read())
        .contains("\"userId\":\"" + user + "\"")
        .contains("\"profile\":{\"displayName\":\"An\"", "\"bio\":\"Thích biển\"")
        .contains("\"interests\":{\"styles\":[\"NATURE\"],\"interests\":[\"BEACH\"]}")
        .contains("\"budget\":{\"budgetMinor\":5000000,\"budgetCurrency\":\"VND\"}")
        .contains("\"activity\":[{\"type\":\"PREFERENCE_UPDATED\"", "PROFILE_UPDATED")
        .doesNotContain("@example.test", "+84901234567", "1990-05-01", "email", "phone");
  }

  @ParameterizedTest
  @CsvSource({"profile, Thích biển", "interests, BEACH", "budget, budgetMinor", "activity, type"})
  void leavesOutARevokedGroupFromTheNextRead(String group, String onlyInThatGroup) {
    assertThat(setConsent(group, "{\"enabled\":false}")).isEqualTo(200);

    assertThat(read()).doesNotContain("\"" + group + "\":{", "\"" + group + "\":[", onlyInThatGroup);
  }

  @Test
  void returnsOnlyTheUserIdWhenEverythingIsRevoked() {
    for (String group : List.of("profile", "interests", "budget", "activity")) {
      setConsent(group, "{\"enabled\":false}");
    }

    assertThat(read()).isEqualTo("{\"userId\":\"" + user + "\"}");
  }

  @Test
  void storesTheConsentAndRecordsTheChange() {
    var response =
        send("PUT", "/api/users/me/consents/budget", token, "{\"enabled\":false}").body();

    assertThat(response).contains("\"budget\":false", "\"profile\":true");
    assertThat(call("GET", "/api/users/me", token).body()).contains("\"budget\":false");
    assertThat(read()).contains("CONSENT_CHANGED");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {"location|{\"enabled\":true}|dataGroup", "budget|{}|enabled"})
  void rejectsAnUnknownGroupOrAMissingValue(String group, String body, String field) {
    var response = send("PUT", "/api/users/me/consents/" + group, token, body);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("\"field\":\"" + field + "\"");
  }

  @Test
  void showsOnlyTheTwentyNewestActivities() {
    for (int i = 0; i < 25; i++) {
      setConsent("budget", "{\"enabled\":true}");
    }

    assertThat(read().split("\"type\"", -1)).hasSize(21);
  }

  @Test
  void refusesAnyoneWithoutTheScope() {
    String path = "/api/ai/users/" + user + "/profile";

    assertThat(call("GET", path, token).statusCode()).isEqualTo(403);
    assertThat(call("GET", path, serviceToken("email")).statusCode()).isEqualTo(403);
    assertThat(call("GET", path, null).statusCode()).isEqualTo(401);
  }

  @Test
  void answersNotFoundForAnUnknownUser() {
    assertThat(call("GET", "/api/ai/users/" + UUID.randomUUID() + "/profile", ai).statusCode())
        .isEqualTo(404);
  }
}
