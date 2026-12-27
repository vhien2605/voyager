package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** TC-001 (API) và TC-003 (danh sách, chi tiết). */
class TripApiIntegrationTest extends ApiTestSupport {

  @Test
  void createWithNameOnly() {
    var u = person();
    var response = call("POST", "/api/trips", u, "{\"name\":\"Hà Giang 3 ngày\"}");

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(response.headers().firstValue("ETag")).hasValue("\"1\"");
    var b = body(response);
    String id = b.path("id").asString();
    assertThat(response.headers().firstValue("Location")).hasValue("/api/trips/" + id);
    assertThat(b.path("name").asString()).isEqualTo("Hà Giang 3 ngày");
    assertThat(b.path("status").asString()).isEqualTo("DRAFT");
    assertThat(b.path("travelers").asInt()).isEqualTo(1);
    assertThat(b.path("startDate").isNull()).isTrue();
    assertThat(b.path("destinations").size()).isZero();
    assertThat(b.path("revision").asLong()).isEqualTo(1);
    assertThat(b.path("dayCount").asInt()).isZero();
    assertThat(b.path("myRole").asString()).isEqualTo("OWNER");
    assertThat(b.path("members").size()).isEqualTo(1);
    assertThat(b.path("members").get(0).path("userId").asString()).isEqualTo(u.id().toString());
    assertThat(b.path("members").get(0).path("role").asString()).isEqualTo("OWNER");
  }

  @Test
  void createWithAllFieldsAndReadBack() {
    var u = person();
    UUID id =
        createTrip(
            u,
            """
            {"name":"  Hà Giang  ","description":"Mô tả","startDate":"2027-03-01","endDate":"2027-03-03",
             "travelers":4,"budgetVnd":20000000,"goals":["NATURE","PHOTOGRAPHY"],"goalNote":"săn mây",
             "destinations":[{"kind":"PROVINCE","code":"TUYEN_QUANG"},{"kind":"DESTINATION","code":"HOI_AN"}]}
            """);

    var response = call("GET", "/api/trips/" + id, u);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("ETag")).hasValue("\"1\"");
    var b = body(response);
    assertThat(b.path("name").asString()).isEqualTo("Hà Giang");
    assertThat(b.path("description").asString()).isEqualTo("Mô tả");
    assertThat(b.path("startDate").asString()).isEqualTo("2027-03-01");
    assertThat(b.path("endDate").asString()).isEqualTo("2027-03-03");
    assertThat(b.path("dayCount").asInt()).isEqualTo(3);
    assertThat(b.path("travelers").asInt()).isEqualTo(4);
    assertThat(b.path("budgetVnd").asLong()).isEqualTo(20_000_000L);
    assertThat(b.path("goals").toString()).isEqualTo("[\"NATURE\",\"PHOTOGRAPHY\"]");
    assertThat(b.path("goalNote").asString()).isEqualTo("săn mây");
    var destinations = b.path("destinations");
    assertThat(destinations.size()).isEqualTo(2);
    assertThat(destinations.get(0).path("kind").asString()).isEqualTo("PROVINCE");
    assertThat(destinations.get(0).path("code").asString()).isEqualTo("TUYEN_QUANG");
    assertThat(destinations.get(0).path("name").asString()).isEqualTo("Tuyên Quang");
    assertThat(destinations.get(1).path("name").asString()).isEqualTo("Hội An");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"name\":\"\"}|name|SIZE",
        "{\"name\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"}|name|SIZE",
        "{\"name\":\"ok\",\"startDate\":\"2027-03-01\"}|endDate|REQUIRED_TOGETHER",
        "{\"name\":\"ok\",\"startDate\":\"2027-03-03\",\"endDate\":\"2027-03-01\"}|endDate|BEFORE_START",
        "{\"name\":\"ok\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-31\"}|endDate|TOO_LONG",
        "{\"name\":\"ok\",\"travelers\":0}|travelers|RANGE",
        "{\"name\":\"ok\",\"travelers\":51}|travelers|RANGE",
        "{\"name\":\"ok\",\"budgetVnd\":-1}|budgetVnd|RANGE",
        "{\"name\":\"ok\",\"budgetVnd\":100000000001}|budgetVnd|RANGE",
        "{\"name\":\"ok\",\"goals\":[\"SKI\"]}|goals|UNKNOWN",
        "{\"name\":\"Đà\\u0007Lạt\"}|name|CONTROL_CHAR"
      })
  void invalidInputIsRejectedAndNothingCreated(String json, String field, String fieldCode) {
    var u = person();
    var response = call("POST", "/api/trips", u, json);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION");
    var errors = new ArrayList<String>();
    body(response).path("errors").forEach(e -> errors.add(e.path("field").asString() + ":" + e.path("code").asString()));
    assertThat(errors).containsExactly(field + ":" + fieldCode);
    assertThat(countTripsOf(u)).isZero();
  }

  @Test
  void boundaryValuesAccepted() {
    var u = person();
    var response =
        call(
            "POST",
            "/api/trips",
            u,
            "{\"name\":\"" + "a".repeat(120) + "\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-30\","
                + "\"travelers\":50,\"budgetVnd\":100000000000}");
    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(body(response).path("dayCount").asInt()).isEqualTo(30);
  }

  @Test
  void malformedBodyOrDateIsValidationError() {
    var u = person();
    assertThat(call("POST", "/api/trips", u, "{\"name\":").statusCode()).isEqualTo(400);
    var badDate = call("POST", "/api/trips", u, "{\"name\":\"ok\",\"startDate\":\"01/03/2027\"}");
    assertThat(badDate.statusCode()).isEqualTo(400);
    assertThat(code(badDate)).isEqualTo("VALIDATION");
    var badKind =
        call("POST", "/api/trips", u, "{\"name\":\"ok\",\"destinations\":[{\"kind\":\"CITY\",\"code\":\"X\"}]}");
    assertThat(badKind.statusCode()).isEqualTo(400);
    assertThat(countTripsOf(u)).isZero();
  }

  @Test
  void unknownRegionIs422AndNothingCreated() {
    var u = person();
    var response =
        call(
            "POST",
            "/api/trips",
            u,
            "{\"name\":\"ok\",\"destinations\":[{\"kind\":\"PROVINCE\",\"code\":\"ATLANTIS\"}]}");
    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(code(response)).isEqualTo("REGION_NOT_FOUND");
    assertThat(countTripsOf(u)).isZero();
  }

  @Test
  void duplicateOrIncompleteDestinationsRejected() {
    var u = person();
    var dup =
        call(
            "POST",
            "/api/trips",
            u,
            "{\"name\":\"ok\",\"destinations\":[{\"kind\":\"PROVINCE\",\"code\":\"DA_NANG\"},"
                + "{\"kind\":\"PROVINCE\",\"code\":\"DA_NANG\"}]}");
    assertThat(dup.statusCode()).isEqualTo(422);
    assertThat(code(dup)).isEqualTo("DUPLICATE_DESTINATION");
    for (String bad :
        List.of("[{\"kind\":\"PROVINCE\"}]", "[{\"code\":\"DA_NANG\"}]", "[{\"kind\":\"PROVINCE\",\"code\":\" \"}]", "[null]")) {
      var response = call("POST", "/api/trips", u, "{\"name\":\"ok\",\"destinations\":" + bad + "}");
      assertThat(response.statusCode()).as(bad).isEqualTo(400);
      assertThat(body(response).path("errors").get(0).path("field").asString()).isEqualTo("destinations");
    }
    assertThat(PLACES.regionCalls).hasValue(0);
    assertThat(countTripsOf(u)).isZero();
  }

  @Test
  void regionsDownIs503() {
    // Cache của context có thể đã có từ test khác; tên lạ vẫn phải 422 hoặc 503, không tạo Trip.
    PLACES.regionStatus = 500;
    var u = person();
    var response =
        call("POST", "/api/trips", u, "{\"name\":\"ok\",\"destinations\":[{\"kind\":\"PROVINCE\",\"code\":\"NOPE\"}]}");
    assertThat(response.statusCode()).isIn(422, 503);
    assertThat(countTripsOf(u)).isZero();
  }

  @Test
  void unknownPathAndMethod() {
    var u = person();
    assertThat(call("GET", "/api/nothing", u).statusCode()).isEqualTo(404);
    assertThat(call("PUT", "/api/trips", u, "{}").statusCode()).isEqualTo(405);
    assertThat(call("GET", "/actuator", u).statusCode()).isIn(401, 403);
  }

  @Test
  void withoutTokenIs401() {
    assertThat(call("POST", "/api/trips", null, "{\"name\":\"x\"}").statusCode()).isEqualTo(401);
    assertThat(call("GET", "/api/trips", null).statusCode()).isEqualTo(401);
    var forged = send("GET", "/api/trips", token(UUID.randomUUID(), OTHER_KEY, List.of("USER")), null, null);
    assertThat(forged.statusCode()).isEqualTo(401);
    assertThat(code(forged)).isEqualTo("UNAUTHENTICATED");
  }

  @Test
  void tokenWithoutRealmAccessIs403() {
    var claims =
        new com.nimbusds.jwt.JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(UUID.randomUUID().toString())
            .issueTime(new java.util.Date())
            .expirationTime(new java.util.Date(System.currentTimeMillis() + 60_000))
            .build();
    var jwt = new com.nimbusds.jwt.SignedJWT(new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.RS256), claims);
    try {
      jwt.sign(new com.nimbusds.jose.crypto.RSASSASigner(KEY));
    } catch (com.nimbusds.jose.JOSEException e) {
      throw new IllegalStateException(e);
    }
    assertThat(send("GET", "/api/trips", jwt.serialize(), null, null).statusCode()).isEqualTo(403);
  }

  @Test
  void goalsRoundTripThroughDatabase() {
    var u = person();
    UUID none = createTrip(u, "{\"name\":\"a\",\"goals\":[]}");
    assertThat(body(call("GET", "/api/trips/" + none, u)).path("goals").size()).isZero();
  }

  @Test
  void tokenWithoutUserRoleIs403() {
    var noRole = send("GET", "/api/trips", token(UUID.randomUUID(), KEY, List.of()), null, null);
    assertThat(noRole.statusCode()).isEqualTo(403);
  }

  @Test
  void outsiderGets404() {
    var owner = person();
    UUID id = createTrip(owner);
    var response = call("GET", "/api/trips/" + id, person());
    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(code(response)).isEqualTo("TRIP_NOT_FOUND");
    assertThat(call("GET", "/api/trips/" + UUID.randomUUID(), owner).statusCode()).isEqualTo(404);
    assertThat(call("GET", "/api/trips/not-a-uuid", owner).statusCode()).isEqualTo(404);
  }

  @Test
  void listByTabWithRoles() {
    var a = person();
    var b = person();
    UUID t1 = createTrip(a, "{\"name\":\"T1\"}");
    UUID t2 = createTrip(b, "{\"name\":\"T2\"}");
    UUID t3 = createTrip(b, "{\"name\":\"T3\"}");
    UUID t4 = createTrip(b, "{\"name\":\"T4\"}");
    // Dựng trạng thái và vai trò thẳng trong DB: chuyển trạng thái là việc của TC-005.
    setStatus(t2, "CONFIRMED", "2027-03-01", "2027-03-03");
    setStatus(t3, "COMPLETED", "2026-03-01", "2026-03-03");
    setStatus(t4, "CANCELLED", null, null);
    addMember(t2, a, "EDITOR");
    addMember(t3, a, "VIEWER");
    touch(t1, 1);
    touch(t2, 2);
    touch(t3, 3);

    assertThat(names(a, "ALL")).containsExactly("T3", "T2", "T1");
    assertThat(names(a, "PLANNING")).containsExactly("T1");
    assertThat(names(a, "CONFIRMED")).containsExactly("T2");
    assertThat(names(a, "HISTORY")).containsExactly("T3");
    assertThat(names(a, "CANCELLED")).isEmpty();
    assertThat(names(b, "CANCELLED")).containsExactly("T4");

    var page = body(call("GET", "/api/trips?tab=ALL", a));
    assertThat(page.path("total").asInt()).isEqualTo(3);
    assertThat(page.path("size").asInt()).isEqualTo(20);
    assertThat(page.path("page").asInt()).isZero();
    var t2Card = page.path("items").get(1);
    assertThat(t2Card.path("myRole").asString()).isEqualTo("EDITOR");
    assertThat(t2Card.path("status").asString()).isEqualTo("CONFIRMED");
    assertThat(t2Card.path("startDate").asString()).isEqualTo("2027-03-01");
    assertThat(t2Card.path("activityCount").asInt()).isZero();
    assertThat(t2Card.path("cover").isNull()).isTrue();

    var second = body(call("GET", "/api/trips?tab=ALL&size=2&page=1", a));
    assertThat(second.path("items").size()).isEqualTo(1);
    assertThat(second.path("items").get(0).path("name").asString()).isEqualTo("T1");
    assertThat(body(call("GET", "/api/trips/" + t2, a)).path("myRole").asString()).isEqualTo("EDITOR");
  }

  @Test
  void listDefaultsAndBadParameters() {
    var a = person();
    createTrip(a);
    assertThat(body(call("GET", "/api/trips", a)).path("total").asInt()).isEqualTo(1);
    assertThat(call("GET", "/api/trips?size=50", a).statusCode()).isEqualTo(200);
    for (String query : List.of("tab=FOO", "size=0", "size=51", "page=-1", "size=abc")) {
      var response = call("GET", "/api/trips?" + query, a);
      assertThat(response.statusCode()).as(query).isEqualTo(400);
      assertThat(code(response)).as(query).isEqualTo("VALIDATION");
    }
  }

  private List<String> names(Person who, String tab) {
    var out = new ArrayList<String>();
    body(call("GET", "/api/trips?tab=" + tab, who)).path("items").forEach(i -> out.add(i.path("name").asString()));
    return out;
  }

  private void setStatus(UUID trip, String status, String start, String end) {
    jdbc.update(
        "update trips set status = ?, start_date = ?::date, end_date = ?::date where id = ?",
        status, start, end, trip);
  }

  private void addMember(UUID trip, Person who, String role) {
    jdbc.update(
        "insert into trip_members (trip_id, user_id, role, joined_at) values (?, ?, ?, now())",
        trip, who.id(), role);
  }

  private void touch(UUID trip, int minutesAgoInverse) {
    jdbc.update(
        "update trips set updated_at = timestamptz '2027-01-01 00:00:00+00' + make_interval(mins => ?) where id = ?",
        minutesAgoInverse, trip);
  }
}
