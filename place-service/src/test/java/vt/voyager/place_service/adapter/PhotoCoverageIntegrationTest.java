package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;

/** TC-013 (place-coverage): {@code GET /internal/photo-coverage}. */
class PhotoCoverageIntegrationTest extends CoverageTestSupport {
  static final List<String> SOURCES = List.of("CURATED", "WIKIDATA_P18", "OSM_TAG", "COMMONS_CATEGORY");
  static final List<String> STATUSES = List.of("PENDING", "RESOLVED", "REJECTED", "FAILED");
  static final List<String> REASONS =
      List.of("LICENSE", "NO_AUTHOR", "NOT_FOUND", "UNSUPPORTED_MEDIA", "HOST", "DUPLICATE", "LIMIT");

  @Autowired PhotoCandidateRepository queue;
  final JsonMapper json = JsonMapper.builder().build();

  JsonNode coverage() {
    var response = get("/internal/photo-coverage", TOKEN);
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body());
  }

  @Test
  void missingOrWrongTokenIsUnauthorized() {
    var missing = get("/internal/photo-coverage", null);
    assertThat(missing.statusCode()).isEqualTo(401);
    assertThat(missing.body()).contains("\"code\":\"INVALID_INTERNAL_TOKEN\"");
    assertThat(get("/internal/photo-coverage", TOKEN + "x").statusCode()).isEqualTo(401);
  }

  @Test
  void aFreshDatabaseReportsEveryKeyAsZero() {
    JsonNode body = coverage();

    for (String source : SOURCES) {
      for (String status : STATUSES) {
        assertThat(body.path("candidates").path(source).path(status).asInt(-1)).as(source + "." + status).isZero();
      }
    }
    for (String reason : REASONS) {
      assertThat(body.path("rejected").path(reason).asInt(-1)).as(reason).isZero();
    }
    for (String status : List.of("PENDING", "EXPANDED", "NOT_FOUND", "FAILED")) {
      assertThat(body.path("categories").path(status).asInt(-1)).as(status).isZero();
    }
    assertThat(body.path("curatedUnlinked")).hasSize(8);
    JsonNode first = body.path("curatedUnlinked").path(0);
    assertThat(first.has("osmRef")).isTrue();
    assertThat(first.has("fileTitle")).isTrue();
    assertThat(first.has("note")).isTrue();
    assertThat(body.path("google").path("enabled").asBoolean(true)).isFalse();
    for (String status : List.of("PENDING", "LINKED", "NO_MATCH", "AMBIGUOUS", "CONFLICT", "FAILED")) {
      assertThat(body.path("google").path("links").path(status).asInt(-1)).as(status).isZero();
    }
  }

  @Test
  void countsFollowTheQueue() {
    ingestDaNang();
    assertThat(queue.enqueueCurated(Instant.now())).isEqualTo(1);
    jdbc.update(
        "insert into photo_candidates (id, place_id, source, file_title, status, reason, next_attempt_at)"
            + " values (gen_random_uuid(), ?::uuid, 'OSM_TAG', 'L1.jpg', 'REJECTED', 'LICENSE', now()),"
            + " (gen_random_uuid(), ?::uuid, 'OSM_TAG', 'L2.jpg', 'REJECTED', 'LICENSE', now())",
        seed("0001"),
        seed("0001"));

    JsonNode body = coverage();

    assertThat(body.path("candidates").path("CURATED").path("PENDING").asInt()).isEqualTo(1);
    assertThat(body.path("candidates").path("OSM_TAG").path("PENDING").asInt()).isEqualTo(1);
    assertThat(body.path("candidates").path("OSM_TAG").path("REJECTED").asInt()).isEqualTo(2);
    assertThat(body.path("rejected").path("LICENSE").asInt()).isEqualTo(2);
    assertThat(body.path("curatedUnlinked")).hasSize(7);
    assertThat(body.path("curatedUnlinked").toString()).doesNotContain("node/7962462262");
  }
}
