package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** TC-007, TC-008: hồ sơ của chính mình, qua HTTP thật và PostgreSQL thật. */
class ProfileApiIntegrationTest extends ApiTestSupport {

  @Autowired JdbcTemplate jdbc;

  @Test
  void firstCallCreatesProfileWithDefaultsAndAllConsentsOn() {
    UUID user = UUID.randomUUID();

    HttpResponse<String> response = getMe(token(user, KEY, List.of("USER"), 300));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .contains("\"userId\":\"" + user + "\"")
        .contains("\"email\":\"" + user + "@example.test\"")
        .contains("\"displayName\":\"Nguyen An\"")
        .contains("\"language\":\"vi\"")
        .contains("\"currency\":\"VND\"")
        .contains("\"profile\":true", "\"interests\":true", "\"budget\":true", "\"activity\":true");
  }

  @Test
  void concurrentFirstCallsCreateExactlyOneProfile() throws Exception {
    UUID user = UUID.randomUUID();
    String token = token(user, KEY, List.of("USER"), 300);

    try (var pool = Executors.newFixedThreadPool(10)) {
      var calls = IntStream.range(0, 10).mapToObj(i -> pool.submit(() -> getMe(token))).toList();
      for (var call : calls) {
        assertThat(call.get().statusCode()).isEqualTo(200);
      }
    }

    assertThat(count("users", user)).isEqualTo(1);
    assertThat(count("ai_consents", user)).isEqualTo(4);
  }

  @Test
  void rejectsMissingExpiredAndForgedTokensWithoutCreatingData() {
    UUID user = UUID.randomUUID();

    HttpResponse<String> anonymous = getMe(null);
    assertThat(anonymous.statusCode()).isEqualTo(401);
    assertThat(anonymous.body()).contains("\"code\":\"UNAUTHENTICATED\"");
    assertThat(getMe(token(user, KEY, List.of("USER"), -3600)).statusCode()).isEqualTo(401);
    assertThat(getMe(token(user, OTHER_KEY, List.of("USER"), 300)).statusCode()).isEqualTo(401);
    assertThat(count("users", user)).isZero();
  }

  @Test
  void rejectsTokenWithoutUserRole() {
    UUID user = UUID.randomUUID();

    HttpResponse<String> response = getMe(token(user, KEY, List.of(), 300));
    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(response.body()).contains("\"code\":\"FORBIDDEN\"");
    assertThat(count("users", user)).isZero();
  }

  @Test
  void refusesASecondAccountWithAnEmailThatIsAlreadyUsed() {
    UUID owner = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    String email = owner + "@example.test";
    getMe(token(owner, email, KEY, List.of("USER"), 300));

    HttpResponse<String> response = getMe(token(other, email, KEY, List.of("USER"), 300));

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(response.body()).contains("\"code\":\"EMAIL_ALREADY_USED\"");
    assertThat(count("users", other)).isZero();
  }

  private int count(String table, UUID user) {
    return jdbc.queryForObject(
        "select count(*) from " + table + " where user_id = ?", Integer.class, user);
  }

  private HttpResponse<String> getMe(String token) {
    return call("GET", "/api/users/me", token);
  }
}
