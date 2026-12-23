package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.GenericContainer;

/** TC-004 của M16: hai tab cùng sửa thì không ghi đè nhau và không lỗi 500. */
class ProfileConflictIntegrationTest extends ApiTestSupport {
  private static final int ROUNDS = 50;

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  private String token;

  @BeforeEach
  void member() {
    token = token(UUID.randomUUID(), KEY, List.of("USER"), 300);
    call("GET", "/api/users/me", token);
  }

  @Test
  void aTabWithAnOldVersionIsToldSoAndSavesNothing() {
    assertThat(save("Tab một", 0).body()).contains("\"version\":1");

    var late = save("Tab hai", 0);

    assertThat(late.statusCode()).isEqualTo(409);
    assertThat(late.body()).contains("\"code\":\"VERSION_CONFLICT\"");
    assertThat(me()).contains("\"displayName\":\"Tab một\"", "\"version\":1");
    assertThat(save("Tab hai", 1).statusCode()).isEqualTo(200);
  }

  @Test
  void theVersionIsRequired() {
    var response =
        send(
            "PUT",
            "/api/users/me",
            token,
            "{\"displayName\":\"A\",\"language\":\"vi\",\"currency\":\"VND\"}");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("\"field\":\"version\"");
  }

  @Test
  void twoTabsSavingTogetherKeepExactlyOneOfThem() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      int version = round;
      String one = "Một " + round;
      String two = "Hai " + round;

      List<HttpResponse<String>> answers = together(List.of(() -> save(one, version), () -> save(two, version)));

      assertThat(answers).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 409);
      var refused = answers.stream().filter(r -> r.statusCode() == 409).findFirst().orElseThrow();
      assertThat(refused.body()).contains("VERSION_CONFLICT");
      String winner = answers.getFirst().statusCode() == 200 ? one : two;
      assertThat(me()).contains("\"displayName\":\"" + winner + "\"");
    }
  }

  @Test
  void savingTheFormNeverUndoesTheVisibilityChosenMeanwhile() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      int version = round;
      String level = round % 2 == 0 ? "ONLY_ME" : "MEMBERS";
      int number = round;

      List<HttpResponse<String>> answers =
          together(
              List.of(
                  () -> save("Lượt " + number, version),
                  () ->
                      send(
                          "PUT",
                          "/api/users/me/visibility",
                          token,
                          "{\"visibility\":\"" + level + "\"}")));

      assertThat(answers).extracting(HttpResponse::statusCode).containsExactly(200, 200);
      assertThat(me()).contains("\"visibility\":\"" + level + "\"");
    }
  }

  @Test
  void switchingTwoAiPermissionsTogetherNeverFailsWithAServerError() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      boolean enabled = round % 2 == 1;

      List<HttpResponse<String>> answers =
          together(List.of(() -> consent("budget", enabled), () -> consent("activity", enabled)));

      assertThat(answers)
          .extracting(HttpResponse::statusCode)
          .allMatch(status -> status == 200 || status == 409)
          .contains(200);
      // Người bị 409 bấm lại thì được, và cả hai lựa chọn đều còn.
      consent("budget", enabled);
      consent("activity", enabled);
      assertThat(me()).contains("\"budget\":" + enabled, "\"activity\":" + enabled);
    }
  }

  private HttpResponse<String> save(String name, int version) {
    return send(
        "PUT",
        "/api/users/me",
        token,
        "{\"displayName\":\"%s\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":%d}"
            .formatted(name, version));
  }

  private HttpResponse<String> consent(String group, boolean enabled) {
    return send("PUT", "/api/users/me/consents/" + group, token, "{\"enabled\":" + enabled + "}");
  }

  private String me() {
    return call("GET", "/api/users/me", token).body();
  }
}
