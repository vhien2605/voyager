package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** TC-002 bước 2–4, FR-002: thay danh sách điểm đến. Bước 5 (503, cache) ở HttpRegionDirectoryTest. */
class TripDestinationIntegrationTest extends ApiTestSupport {

  private static String body(String... items) {
    return "{\"destinations\":[" + String.join(",", items) + "]}";
  }

  private static String province(String code) {
    return "{\"kind\":\"PROVINCE\",\"code\":\"" + code + "\"}";
  }

  private static String provinces(int count) {
    return IntStream.rangeClosed(1, count)
        .mapToObj(i -> province("P%02d".formatted(i)))
        .collect(Collectors.joining(","));
  }

  private String names(java.util.UUID trip, Person owner) {
    var list = body(call("GET", "/api/trips/" + trip, owner)).path("destinations");
    var out = new StringBuilder();
    list.forEach(d -> out.append(d.path("name").asString()).append(';'));
    return out.toString();
  }

  @Test
  void replacesTheListInOrderWithNames() {
    var owner = person();
    var trip = createTrip(owner);

    var response =
        call(
            "PUT",
            "/api/trips/" + trip + "/destinations",
            owner,
            body("{\"kind\":\"DESTINATION\",\"code\":\"HOI_AN\"}", province("DA_NANG")),
            "\"1\"");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(etag(response)).isEqualTo("\"2\"");
    var list = body(response).path("destinations");
    assertThat(list.get(0).path("kind").asString()).isEqualTo("DESTINATION");
    assertThat(list.get(0).path("name").asString()).isEqualTo("Hội An");
    assertThat(list.get(1).path("name").asString()).isEqualTo("Đà Nẵng");
  }

  @Test
  void unknownRegionDuplicateAndLimitChangeNothing() {
    var owner = person();
    var trip = createTrip(owner);
    var path = "/api/trips/" + trip + "/destinations";
    assertThat(call("PUT", path, owner, body(province("DA_NANG")), "\"1\"").statusCode())
        .isEqualTo(200);

    var unknown = call("PUT", path, owner, body(province("ATLANTIS")), "\"2\"");
    assertThat(unknown.statusCode()).isEqualTo(422);
    assertThat(code(unknown)).isEqualTo("REGION_NOT_FOUND");

    var duplicate = call("PUT", path, owner, body(province("HA_NOI"), province("HA_NOI")), "\"2\"");
    assertThat(duplicate.statusCode()).isEqualTo(422);
    assertThat(code(duplicate)).isEqualTo("DUPLICATE_DESTINATION");

    var tooMany = call("PUT", path, owner, body(provinces(21)), "\"2\"");
    assertThat(tooMany.statusCode()).isEqualTo(422);
    assertThat(code(tooMany)).isEqualTo("LIMIT_EXCEEDED");

    assertThat(names(trip, owner)).isEqualTo("Đà Nẵng;");
    assertThat(revision(trip)).isEqualTo(2);

    var twenty = call("PUT", path, owner, body(provinces(20)), "\"2\"");
    assertThat(twenty.statusCode()).isEqualTo(200);
    assertThat(body(twenty).path("destinations").size()).isEqualTo(20);
  }

  @Test
  void unknownKindIsAValidationError() {
    var owner = person();
    var trip = createTrip(owner);

    var response =
        call(
            "PUT",
            "/api/trips/" + trip + "/destinations",
            owner,
            body("{\"kind\":\"CITY\",\"code\":\"DA_NANG\"}"),
            "\"1\"");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION");
  }

  @Test
  void missingListIsAValidationErrorAndViewerIsRefused() {
    var owner = person();
    var viewer = person();
    var trip = createTrip(owner);
    addMember(trip, viewer, "VIEWER");
    var path = "/api/trips/" + trip + "/destinations";

    var missing = call("PUT", path, owner, "{}", "\"1\"");
    assertThat(missing.statusCode()).isEqualTo(400);
    assertThat(code(missing)).isEqualTo("VALIDATION");
    assertThat(call("PUT", path, viewer, body(province("DA_NANG")), "\"1\"").statusCode())
        .isEqualTo(403);
    // Danh sách rỗng là hợp lệ: bỏ hết điểm đến.
    var empty = call("PUT", path, owner, body(), "\"1\"");
    assertThat(empty.statusCode()).isEqualTo(200);
    assertThat(body(empty).path("destinations").size()).isZero();
  }
}
