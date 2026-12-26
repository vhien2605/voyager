package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** TC-015: {@code /internal/**} với token, lỗi tham số, chạy song song (FR-004, FR-012, FR-014). */
@ExtendWith(OutputCaptureExtension.class)
class IngestInternalApiIntegrationTest extends IngestTestSupport {
  private static final String DA_NANG = "{\"province\":\"DA_NANG\"}";

  @Test
  void startReturnsAcceptedWithLocation() {
    var response = post("/internal/ingest-runs", DA_NANG, TOKEN);
    assertThat(response.statusCode()).isEqualTo(202);
    assertThat(response.headers().firstValue("Location").orElseThrow())
        .matches("/internal/ingest-runs/[0-9a-f-]{36}");
    assertThat(response.body()).contains("\"status\":\"PENDING\"", "\"stage\":\"DOWNLOAD\"", "\"sourceDate\":null");
  }

  @Test
  void missingOrWrongTokenIsUnauthorized(CapturedOutput output) {
    var missing = post("/internal/ingest-runs", DA_NANG, null);
    assertThat(missing.statusCode()).isEqualTo(401);
    assertThat(missing.body()).contains("\"code\":\"INVALID_INTERNAL_TOKEN\"");
    String wrong = TOKEN.substring(0, TOKEN.length() - 1) + "X";
    assertThat(post("/internal/ingest-runs", DA_NANG, wrong).statusCode()).isEqualTo(401);
    assertThat(get("/internal/ingest-runs/" + UUID.randomUUID(), "short").statusCode()).isEqualTo(401);
    assertThat(jdbc.queryForObject("select count(*) from ingest_runs", Integer.class)).isZero();
    assertThat(output).doesNotContain(TOKEN);
  }

  @Test
  void tokenWithSurroundingSpacesStillMatches() {
    assertThat(post("/internal/ingest-runs", DA_NANG, " " + TOKEN + " ").statusCode()).isEqualTo(202);
  }

  @Test
  void unknownOrUnconfiguredProvinceIsRejected() {
    for (String body : new String[] {"{\"province\":\"HA_GIANG\"}", "{}", "{\"province\":\"da nang\"}", ""}) {
      var response = post("/internal/ingest-runs", body, TOKEN);
      assertThat(response.statusCode()).as(body).isEqualTo(400);
      assertThat(response.body()).as(body).contains("\"code\":\"INVALID_PROVINCE\"");
    }
  }

  @Test
  void secondStartWhileActiveConflicts() {
    var first = post("/internal/ingest-runs", DA_NANG, TOKEN);
    String id = first.headers().firstValue("Location").orElseThrow().replace("/internal/ingest-runs/", "");
    var second = post("/internal/ingest-runs", DA_NANG, TOKEN);
    assertThat(second.statusCode()).isEqualTo(409);
    assertThat(second.body()).contains("\"code\":\"INGEST_RUN_ACTIVE\"", "\"activeRunId\":\"" + id + "\"");
  }

  @Test
  void readErrors() {
    assertThat(get("/internal/ingest-runs/abc", TOKEN).body()).contains("\"code\":\"INVALID_RUN_ID\"");
    var missing = get("/internal/ingest-runs/" + UUID.randomUUID(), TOKEN);
    assertThat(missing.statusCode()).isEqualTo(404);
    assertThat(missing.body()).contains("\"code\":\"INGEST_RUN_NOT_FOUND\"");
    String run =
        post("/internal/ingest-runs", DA_NANG, TOKEN).headers().firstValue("Location").orElseThrow();
    assertThat(get(run + "/candidates", TOKEN).body()).contains("\"code\":\"INVALID_FILTER\"");
    assertThat(get(run + "/candidates?outcome=BOGUS", TOKEN).body()).contains("\"code\":\"INVALID_FILTER\"");
    for (String query : new String[] {"size=201", "size=0", "page=-1", "page=x"}) {
      var response = get(run + "/candidates?outcome=AMBIGUOUS&" + query, TOKEN);
      assertThat(response.statusCode()).as(query).isEqualTo(400);
      assertThat(response.body()).as(query).contains("\"code\":\"INVALID_PAGE\"");
    }
    assertThat(get(run + "/candidates?outcome=AMBIGUOUS&size=200", TOKEN).statusCode()).isEqualTo(200);
    var unknownRun = get("/internal/ingest-runs/" + UUID.randomUUID() + "/candidates?outcome=CREATED", TOKEN);
    assertThat(unknownRun.statusCode()).isEqualTo(404);
    assertThat(get("/internal/ingest-runs/abc/candidates?outcome=CREATED", TOKEN).body())
        .contains("\"code\":\"INVALID_RUN_ID\"");
  }

  @Test
  void publicApiIsNotFiltered() {
    assertThat(get("/api/places").statusCode()).isEqualTo(200);
  }
}
