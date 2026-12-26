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

/** TC-010: sở thích, phong cách, ngân sách. */
class PreferenceIntegrationTest extends ApiTestSupport {

  private static final String PATH = "/api/users/me/preferences";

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

  private String me() {
    return call("GET", "/api/users/me", token).body();
  }

  @Test
  void startsEmpty() {
    assertThat(me())
        .contains(
            "\"preferences\":{\"styles\":[],\"interests\":[],\"budgetMinor\":null,"
                + "\"budgetCurrency\":null,\"personalized\":true,\"inviteDismissed\":false}");
  }

  @Test
  void replacesTheWholePreferenceWithoutDuplicates() {
    send("PUT", PATH, token, "{\"styles\":[\"FOOD\"],\"interests\":[\"BEACH\"]}");

    var response =
        send(
            "PUT",
            PATH,
            token,
            "{\"styles\":[\"NATURE\",\"CULTURE\",\"NATURE\"],\"interests\":[\"CAFE\",\"CAFE\"],"
                + "\"budgetMinor\":20000000,\"budgetCurrency\":\"VND\"}");

    String stored =
        "{\"styles\":[\"CULTURE\",\"NATURE\"],\"interests\":[\"CAFE\"],"
            + "\"budgetMinor\":20000000,\"budgetCurrency\":\"VND\"}";
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo(stored);
    // GET /me thêm hai lựa chọn của M18 vào cùng đối tượng.
    assertThat(me())
        .contains(
            "\"preferences\":"
                + stored.replace("}", ",\"personalized\":true,\"inviteDismissed\":false}"));
    assertThat(
            jdbc.queryForList(
                "select type from activity_entries where user_id = ?", String.class, user))
        .containsExactly("PREFERENCE_UPDATED", "PREFERENCE_UPDATED");
  }

  @Test
  void acceptsAZeroBudgetAndAnEmptyBody() {
    assertThat(
            send("PUT", PATH, token, "{\"budgetMinor\":0,\"budgetCurrency\":\"USD\"}").body())
        .contains("\"budgetMinor\":0");

    assertThat(send("PUT", PATH, token, "{}").statusCode()).isEqualTo(200);
    assertThat(me()).contains("\"budgetMinor\":null");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"budgetMinor\":-1,\"budgetCurrency\":\"VND\"}|budgetMinor",
        "{\"budgetMinor\":5}|budgetCurrency",
        "{\"budgetCurrency\":\"VND\"}|budgetMinor",
        "{\"budgetMinor\":5,\"budgetCurrency\":\"XYZ\"}|budgetCurrency",
        "{\"styles\":[\"LUXURY\"]}|styles",
        "{\"interests\":[\"GOLF\"]}|interests"
      })
  void rejectsAnInvalidValueAndSavesNothing(String json, String field) {
    var response = send("PUT", PATH, token, json);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("VALIDATION_FAILED", "\"field\":\"" + field + "\"");
    assertThat(me()).contains("\"styles\":[]", "\"budgetMinor\":null");
  }

  @Test
  void answersNotFoundWhenThereIsNoProfileYet() {
    var stranger = token(UUID.randomUUID(), KEY, List.of("USER"), 300);

    assertThat(send("PUT", PATH, stranger, "{}").statusCode()).isEqualTo(404);
  }
}
