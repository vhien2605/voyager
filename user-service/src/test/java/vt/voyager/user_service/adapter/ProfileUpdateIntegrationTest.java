package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;

/** TC-009: sửa hồ sơ. */
class ProfileUpdateIntegrationTest extends ApiTestSupport {

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired JdbcTemplate jdbc;

  private UUID user;
  private String token;

  @BeforeEach
  void createProfile() {
    user = UUID.randomUUID();
    token = token(user, KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", token);
  }

  private static String body(String name, String bio, String currency, String birthDate) {
    return """
        {"displayName":"%s","bio":"%s","location":"Đà Nẵng","phone":"+84901234567",
         "birthDate":"%s","language":"en","currency":"%s","version":0}"""
        .formatted(name, bio, birthDate, currency);
  }

  @ParameterizedTest
  @CsvSource({"1, 0", "100, 500"})
  void savesEveryFieldAtTheBoundaries(int nameLength, int bioLength) {
    String name = "n".repeat(nameLength);

    var response =
        send("PUT", "/api/users/me", token, body(name, "b".repeat(bioLength), "USD", "1990-05-01"));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(call("GET", "/api/users/me", token).body())
        .contains("\"displayName\":\"" + name + "\"", "\"currency\":\"USD\"", "\"language\":\"en\"")
        .contains("\"location\":\"Đà Nẵng\"", "\"phone\":\"+84901234567\"")
        .contains("\"birthDate\":\"1990-05-01\"");
    assertThat(activities()).containsExactly("PROFILE_UPDATED");
  }

  @ParameterizedTest
  @CsvSource({
    "0, 10, USD, 1990-05-01, displayName",
    "101, 10, USD, 1990-05-01, displayName",
    "5, 501, USD, 1990-05-01, bio",
    "5, 10, XYZ, 1990-05-01, currency",
    "5, 10, USD, 2999-01-01, birthDate"
  })
  void rejectsAnInvalidFieldAndSavesNothing(
      int nameLength, int bioLength, String currency, String birthDate, String field) {
    var response =
        send(
            "PUT",
            "/api/users/me",
            token,
            body("n".repeat(nameLength), "b".repeat(bioLength), currency, birthDate));

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("VALIDATION_FAILED", "\"field\":\"" + field + "\"");
    assertThat(call("GET", "/api/users/me", token).body())
        .contains("\"displayName\":\"Nguyen An\"", "\"currency\":\"VND\"");
    assertThat(activities()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"displayName\":\"A\",\"language\":\"fr\",\"currency\":\"VND\",\"version\":0}|language",
        "{\"displayName\":\"A\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":0,\"phone\":\"0901\"}|phone",
        "{\"displayName\":\"A\",\"language\":\"vi\",\"version\":0}|currency"
      })
  void namesTheFieldOfOtherInvalidValues(String json, String field) {
    var response = send("PUT", "/api/users/me", token, json);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("\"field\":\"" + field + "\"");
  }

  @Test
  void refusesAnOversizedBodyBeforeReadingItAll() {
    String valid = body("Tên mới", "", "USD", "1990-05-01");
    String oversized = valid.replace("}", ",\"x\":\"" + "a".repeat(70 * 1024) + "\"}");

    var response = send("PUT", "/api/users/me", token, oversized);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("VALIDATION_FAILED");
    assertThat(call("GET", "/api/users/me", token).body())
        .contains("\"displayName\":\"Nguyen An\"");
    assertThat(send("PUT", "/api/users/me", token, valid).statusCode()).isEqualTo(200);
  }

  @Test
  void rejectsABodyThatCannotBeRead() {
    var response = send("PUT", "/api/users/me", token, "{\"birthDate\":\"hôm qua\"}");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("VALIDATION_FAILED");
  }

  @Test
  void clearsOptionalFieldsAndKeepsTheEmail() {
    var response =
        send(
            "PUT",
            "/api/users/me",
            token,
            "{\"displayName\":\"A\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":0,\"bio\":\"\","
                + "\"email\":\"khac@example.test\"}");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains(user + "@example.test").contains("\"bio\":null");
  }

  @Test
  void answersNotFoundWhenThereIsNoProfileYet() {
    var response =
        send(
            "PUT",
            "/api/users/me",
            token(UUID.randomUUID(), KEY, List.of("USER"), 300),
            "{\"displayName\":\"A\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":0}");

    assertThat(response.statusCode()).isEqualTo(404);
  }

  private List<String> activities() {
    return jdbc.queryForList(
        "select type from activity_entries where user_id = ?", String.class, user);
  }
}
