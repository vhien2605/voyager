package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** TC-006, FR-006: khoá lạc quan bằng ETag và If-Match. Phần Activity và phiên bản thêm sau. */
class RevisionIntegrationTest extends ApiTestSupport {

  private UUID tripAtRevision5(Person owner) {
    var trip = createTrip(owner);
    jdbc.update("update trips set revision = 5 where id = ?", trip);
    return trip;
  }

  @Test
  void etagMatchesTheRevisionInTheBody() {
    var owner = person();
    var trip = tripAtRevision5(owner);

    var response = call("GET", "/api/trips/" + trip, owner);

    assertThat(etag(response)).isEqualTo("\"5\"");
    assertThat(body(response).path("revision").asLong()).isEqualTo(5);
  }

  @Test
  void twoParallelEditsOneWins() throws Exception {
    var owner = person();
    var trip = tripAtRevision5(owner);
    var a =
        CompletableFuture.supplyAsync(
            () -> call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"A\"}", "\"5\""));
    var b =
        CompletableFuture.supplyAsync(
            () -> call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"B\"}", "\"5\""));
    List<HttpResponse<String>> both = List.of(a.get(), b.get());

    var won = both.stream().filter(r -> r.statusCode() == 200).toList();
    var lost = both.stream().filter(r -> r.statusCode() == 412).toList();
    assertThat(won).hasSize(1);
    assertThat(lost).hasSize(1);
    assertThat(etag(won.getFirst())).isEqualTo("\"6\"");
    assertThat(code(lost.getFirst())).isEqualTo("STALE_REVISION");
    assertThat(body(lost.getFirst()).path("currentRevision").asLong()).isEqualTo(6);
    assertThat(jdbc.queryForObject("select name from trips where id = ?", String.class, trip))
        .isEqualTo(body(won.getFirst()).path("name").asString());
  }

  @Test
  void malformedIfMatchIsAValidationError() {
    var owner = person();
    var trip = createTrip(owner);
    var response = call("PATCH", "/api/trips/" + trip, owner, "{\"name\":\"X\"}", "\"abc\"");
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION");
  }

  @ParameterizedTest
  @ValueSource(strings = {"PATCH", "DESTINATIONS", "STATUS", "DELETE"})
  void everyWriteRefusesAStaleRevision(String endpoint) {
    var owner = person();
    var trip = tripAtRevision5(owner);
    var path = "/api/trips/" + trip;
    var response =
        switch (endpoint) {
          case "PATCH" -> call("PATCH", path, owner, "{\"name\":\"X\"}", "\"4\"");
          case "DESTINATIONS" ->
              call("PUT", path + "/destinations", owner, "{\"destinations\":[]}", "\"4\"");
          case "STATUS" ->
              call("POST", path + "/status", owner, "{\"target\":\"PLANNING\"}", "\"4\"");
          default -> call("DELETE", path, owner, null, "\"4\"");
        };

    assertThat(response.statusCode()).isEqualTo(412);
    assertThat(body(response).path("currentRevision").asLong()).isEqualTo(5);
    assertThat(revision(trip)).isEqualTo(5);
    assertThat(call("GET", path, owner).statusCode()).isEqualTo(200);
  }
}
