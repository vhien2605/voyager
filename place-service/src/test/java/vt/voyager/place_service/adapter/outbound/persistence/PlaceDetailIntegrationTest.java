package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.adapter.ApiTestSupport;

/** TC-011, TC-012: chi tiết Place đủ trường theo hợp đồng, không có dữ liệu booking. */
class PlaceDetailIntegrationTest extends ApiTestSupport {

  static final UUID A = UUID.fromString("7e570000-0000-4000-8000-0000000000a1");
  static final UUID B = UUID.fromString("7e570000-0000-4000-8000-0000000000b1");
  static final UUID C = UUID.fromString("7e570000-0000-4000-8000-0000000000c1");

  @BeforeEach
  void insertFixtures() {
    insertPlace(A, "Bảo tàng thử nghiệm", "HOI_AN", 0, 120000, 120);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'CULTURE')", A);
    // P6 của OpeningHoursCases: thứ 2 có hai khoảng, các ngày khác không có giờ.
    jdbc.update(
        "insert into opening_periods(place_id, day_of_week, opens, closes, all_day)"
            + " values (?, 1, '07:00', '11:00', false), (?, 1, '13:00', '17:00', false)",
        A,
        A);

    insertPlace(B, "Khách sạn thử nghiệm", "DA_NANG", null, null, null);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'HOTEL')", B);
    jdbc.update(
        "insert into place_provider_refs(place_id, provider, external_id) values (?, 'GOOGLE', 'ChIJ-test-b')",
        B);

    insertPlace(C, "Quán chưa có giờ", "DA_NANG", null, null, null);
    jdbc.update("insert into place_category_links(place_id, category) values (?, 'CAFE')", C);
  }

  @AfterEach
  void removeFixtures() {
    for (UUID id : List.of(A, B, C)) {
      jdbc.update("delete from places where id = ?", id);
    }
  }

  @Test
  void returnsEveryContractFieldWithSevenDaysOfHours() {
    var response = get("/api/places/" + A);

    assertThat(response.statusCode()).isEqualTo(200);
    String body = response.body();
    assertThat((String) JsonPath.read(body, "$.id")).isEqualTo(A.toString());
    assertThat((String) JsonPath.read(body, "$.name")).isEqualTo("Bảo tàng thử nghiệm");
    assertThat((String) JsonPath.read(body, "$.description")).isEqualTo("Mô tả thử nghiệm");
    assertThat((String) JsonPath.read(body, "$.area")).isEqualTo("HOI_AN");
    assertThat((String) JsonPath.read(body, "$.address")).isEqualTo("1 Đường Thử");
    assertThat((List<String>) JsonPath.read(body, "$.categories")).containsExactly("CULTURE");
    assertThat((Object) JsonPath.read(body, "$.latitude")).isNull();
    assertThat((Object) JsonPath.read(body, "$.longitude")).isNull();
    assertThat((Integer) JsonPath.read(body, "$.ticketPrice.minVnd")).isZero();
    assertThat((Integer) JsonPath.read(body, "$.ticketPrice.maxVnd")).isEqualTo(120000);
    assertThat((Object) JsonPath.read(body, "$.ticketPrice.note")).isNull();
    assertThat((Integer) JsonPath.read(body, "$.suggestedDurationMinutes")).isEqualTo(120);
    assertThat((String) JsonPath.read(body, "$.dataUpdatedOn")).isEqualTo("2026-12-25");
    assertThat((List<?>) JsonPath.read(body, "$.photos")).isEmpty();
    assertThat((Boolean) JsonPath.read(body, "$.providerPhotosAvailable")).isFalse();

    assertThat((Boolean) JsonPath.read(body, "$.openingHours.known")).isTrue();
    List<Map<String, Object>> days = JsonPath.read(body, "$.openingHours.days");
    assertThat(days).extracting(d -> d.get("dayOfWeek")).containsExactly(1, 2, 3, 4, 5, 6, 7);
    assertThat((List<Map<String, Object>>) JsonPath.read(body, "$.openingHours.days[0].periods"))
        .containsExactly(
            Map.of("opens", "07:00", "closes", "11:00", "allDay", false),
            Map.of("opens", "13:00", "closes", "17:00", "allDay", false));
    for (int i = 1; i < 7; i++) {
      assertThat((List<?>) JsonPath.read(body, "$.openingHours.days[" + i + "].periods")).isEmpty();
    }
  }

  @Test
  void hotelCarriesNoBookingOrProviderData() {
    var response = get("/api/places/" + B);

    assertThat(response.statusCode()).isEqualTo(200);
    String body = response.body().toLowerCase();
    assertThat(body).doesNotContain("price\":{", "room", "availability", "booking");
    assertThat(body).doesNotContain("google", "chij-test-b");
    assertThat(body.replace("providerphotosavailable", "")).doesNotContain("provider");
    assertThat((Object) JsonPath.read(response.body(), "$.ticketPrice")).isNull();
  }

  /** Place của seed: toạ độ Wikidata và mở cả ngày mọi ngày. */
  @Test
  void seedBeachHasCoordinatesAndAllDayHours() {
    var body = get("/api/places/3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101").body();

    assertThat((String) JsonPath.read(body, "$.name")).isEqualTo("Bãi biển Mỹ Khê");
    assertThat((Double) JsonPath.read(body, "$.latitude")).isEqualTo(16.070278);
    assertThat((Double) JsonPath.read(body, "$.longitude")).isEqualTo(108.246389);
    assertThat((List<Map<String, Object>>) JsonPath.read(body, "$.openingHours.days[*].periods[0]"))
        .hasSize(7)
        .allSatisfy(
            period -> {
              assertThat(period.get("allDay")).isEqualTo(true);
              assertThat(period).containsEntry("opens", null).containsEntry("closes", null);
            });
  }

  @Test
  void placeWithoutHoursIsUnknownNotClosed() {
    var body = get("/api/places/" + C).body();

    assertThat((Boolean) JsonPath.read(body, "$.openingHours.known")).isFalse();
    assertThat((List<?>) JsonPath.read(body, "$.openingHours.days")).isEmpty();
  }

  @Test
  void unknownPlaceIsNotFound() {
    var response = get("/api/places/" + UUID.randomUUID());

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
        type -> assertThat(type).startsWith("application/problem+json"));
    assertThat((String) JsonPath.read(response.body(), "$.code")).isEqualTo("PLACE_NOT_FOUND");
  }

  @Test
  void malformedPlaceIdIsRejected() {
    for (String id : List.of("abc", "7e5700000000400080000000000000a1")) {
      var response = get("/api/places/" + id);

      assertThat(response.statusCode()).as(id).isEqualTo(400);
      assertThat((String) JsonPath.read(response.body(), "$.code")).isEqualTo("INVALID_PLACE_ID");
      assertThat(response.body()).doesNotContain("Exception", "at vt.");
    }
  }

  @Test
  void upperCaseUuidIsTheSamePlace() {
    var response = get("/api/places/" + A.toString().toUpperCase());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat((String) JsonPath.read(response.body(), "$.id")).isEqualTo(A.toString());
  }

  @Test
  void writesAreNotSupported() {
    assertThat(send("POST", "/api/places").statusCode()).isEqualTo(405);
    assertThat(send("DELETE", "/api/places/" + A).statusCode()).isEqualTo(405);
  }

  private void insertPlace(
      UUID id, String name, String area, Integer minVnd, Integer maxVnd, Integer minutes) {
    jdbc.update(
        "insert into places(id, name, description, area, address, ticket_price_min_vnd,"
            + " ticket_price_max_vnd, suggested_duration_minutes, data_updated_on)"
            + " values (?, ?, 'Mô tả thử nghiệm', ?, '1 Đường Thử', ?, ?, ?, date '2026-12-25')",
        id,
        name,
        area,
        minVnd,
        maxVnd,
        minutes);
  }
}
