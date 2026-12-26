package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** B-3: ký tự NUL không được thành lỗi 500 ở bất kỳ chỗ nào ghi hay tìm trong database. */
class ControlCharacterIntegrationTest extends SocialTestSupport {

  @ParameterizedTest
  @CsvSource({"displayName", "bio", "location", "phone"})
  void refusesNulInAProfileField(String field) {
    var an = member();

    var answer =
        send(
            "PUT",
            "/api/users/me",
            an.token(),
            "{\"displayName\":\"An\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":0,\""
                + field
                + "\":\"+84\\u00001\"}");

    assertRefused(answer, field);
  }

  @Test
  void refusesNulInASearch() {
    var an = member();

    assertRefused(send("POST", "/api/users/search", an.token(), "{\"q\":\"an\\u0000\"}"), "q");
    assertRefused(
        call(
            "GET",
            "/api/admin/users?q=an%00",
            token(UUID.randomUUID(), KEY, List.of("USER", "ADMIN"), 300)),
        "q");
  }

  @Test
  void aNulInTheTokenNameDoesNotBreakTheFirstSignIn() {
    var response =
        call("GET", "/api/users/me", namedToken(UUID.randomUUID(), "An\u0000\u202E Bình"));

    assertThat(read(response).get("displayName").asString()).isEqualTo("An Bình");
  }

  private void assertRefused(HttpResponse<String> answer, String field) {
    assertThat(answer.statusCode()).as(answer.body()).isEqualTo(400);
    assertThat(answer.body()).contains("\"field\":\"" + field + "\"");
  }
}
