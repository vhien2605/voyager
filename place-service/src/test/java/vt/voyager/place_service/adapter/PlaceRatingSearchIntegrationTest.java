package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-010: sao, lọc Từ 4 sao và xếp Đánh giá cao ở Khám phá. */
class PlaceRatingSearchIntegrationTest extends ReviewTestSupport {

  /** Từ khoá riêng của mỗi test, để địa điểm của test khác không lọt vào kết quả. */
  private final String tag = "zq" + UUID.randomUUID().toString().substring(0, 8);

  @Test
  void tuBonSaoLocTheoDiemDangHien() {
    var below = rated("a", 5, 390); // 3,9
    var roundedUp = rated("b", 4, 316); // 3,95 hiện 4,0
    var none = named("c");
    var exact = rated("d", 1, 80);

    var found = search("minRating=4");

    assertThat(ids(found)).containsExactly(roundedUp, exact);
    assertThat(found.path("total").asInt()).isEqualTo(2);
    var all = search("");
    assertThat(ids(all)).containsExactly(below, roundedUp, none, exact);
    assertThat(rating(all, 0)).isEqualTo("{\"average\":3.9,\"count\":5}");
    assertThat(rating(all, 1)).isEqualTo("{\"average\":4.0,\"count\":4}");
    assertThat(rating(all, 2)).isEqualTo("null");
  }

  @Test
  void danhGiaCaoXepTheoRankNoiChuaCoOCuoiVaLatTrangDung() {
    var noneFirst = named("a");
    var single = rated("b", 1, 100); // một đánh giá mức 5: rank 72,7
    var many = rated("c", 200, 19200); // 200 đánh giá mức 4,8: rank 94,8
    var low = rated("d", 1, 20);
    var tieSecond = rated("f", 2, 160); // rank 71,7, bằng nhau thì theo tên
    var tieFirst = rated("e", 2, 160);
    var noneLast = named("g");

    var expected = List.of(many, single, tieFirst, tieSecond, low, noneFirst, noneLast);
    assertThat(ids(search("sort=RATING"))).containsExactlyElementsOf(expected);

    var paged = new ArrayList<UUID>();
    for (int page = 0; page < 3; page++) {
      var body = search("sort=RATING&size=3&page=" + page);
      assertThat(body.path("total").asInt()).isEqualTo(7);
      paged.addAll(ids(body));
    }
    assertThat(paged).containsExactlyElementsOf(expected);
    var beyond = search("sort=RATING&minRating=4&size=3&page=9");
    assertThat(ids(beyond)).isEmpty();
    assertThat(beyond.path("total").asInt()).isEqualTo(4);

    // Không từ khoá: cả danh mục, cùng quy tắc.
    var everything =
        jdbc.queryForList(
            "select p.id from places p left join place_ratings r on r.place_id = p.id"
                + " order by r.rank desc nulls last, p.name_key, p.id limit 50",
            UUID.class);
    assertThat(ids(get("/api/places?size=50&sort=RATING"))).containsExactlyElementsOf(everything);
  }

  @Test
  void ketHopVoiMoiBoLoc() {
    var cafe = rated("a", 1, 90, PlaceCategory.CAFE);
    var openCafe = rated("b", 1, 100, PlaceCategory.CAFE);
    rated("c", 1, 100, PlaceCategory.HOTEL);
    rated("d", 1, 40, PlaceCategory.CAFE);
    for (int day = 1; day <= 7; day++) {
      jdbc.update(
          "insert into opening_periods (place_id, day_of_week, all_day) values (?, ?, true)",
          openCafe,
          day);
    }
    var region =
        jdbc.queryForMap("select province_code, destination_code from places where id = ?", cafe);
    var filters = "minRating=4&sort=RATING&category=CAFE&province=" + region.get("province_code");
    if (region.get("destination_code") != null) {
      filters += "&destination=" + region.get("destination_code");
    }

    assertThat(ids(search(filters))).containsExactly(openCafe, cafe);
    var open = search(filters + "&openNow=true");
    assertThat(ids(open)).containsExactly(openCafe);
    assertThat(open.path("total").asInt()).isEqualTo(1);
  }

  @Test
  void vangThamSoThiThuTuNhuCu() {
    rated("b", 1, 100);
    named("a");
    var byName =
        jdbc.queryForList("select id from places order by name_key, id limit 50", UUID.class);

    var plain = get("/api/places?size=50");

    assertThat(ids(plain)).containsExactlyElementsOf(byName);
    assertThat(plain.path("total").asInt()).isEqualTo(count("select count(*) from places"));
    assertThat(plain.path("items")).allSatisfy(item -> assertThat(item.has("rating")).isTrue());
    assertThat(get("/api/places?size=50&sort=NAME")).isEqualTo(plain);
    assertThat(search("sort=NAME")).isEqualTo(search(""));
  }

  @Test
  void giaTriLaBiTuChoi() {
    for (String query :
        List.of(
            "minRating=3",
            "minRating=5",
            "minRating=4.0",
            "minRating=",
            "minRating=4&minRating=4",
            "sort=rating",
            "sort=STARS",
            "sort=",
            "sort=NAME&sort=RATING")) {
      var response = call("GET", "/api/places?" + query, null);
      assertThat(outcome(response)).as(query).isEqualTo("400 INVALID_FILTER");
      assertThat(body(response).path("status").asInt()).as(query).isEqualTo(400);
    }
  }

  @Test
  void theTrangDiaDiemVaApiDiemTraCungMotCon() {
    var place = named("a", PlaceCategory.HOTEL);
    var author = member();
    var first = post(author, draft(place, HOTEL, 5, 4, 4, 5));
    post(member(), draft(place, HOTEL, 3, 3, 4, 4));
    post(member(), draft(place, HOTEL, 5, 5, 5, 4));

    var card = search("").path("items").get(0).path("rating");
    var detail = get("/api/places/" + place).path("rating");
    var full = get("/api/places/" + place + "/rating");

    assertThat(card.toString()).isEqualTo("{\"average\":4.3,\"count\":3}");
    assertThat(detail).isEqualTo(card);
    assertThat(full.path("average")).isEqualTo(card.path("average"));
    assertThat(full.path("count")).isEqualTo(card.path("count"));

    // Xoá đánh giá làm đổi điểm ngay ở lần đọc kế tiếp.
    delete(author, body(first).path("id").asString());
    assertThat(search("minRating=4").path("items").get(0).path("rating").path("count").asInt())
        .isEqualTo(2);
  }

  @Test
  void chuaCoDanhGiaThiRatingLaNull() {
    var never = named("a");
    var emptied = rated("b", 0, 0);

    for (var place : List.of(never, emptied)) {
      var detail = get("/api/places/" + place);
      assertThat(detail.has("rating")).isTrue();
      assertThat(detail.path("rating").isNull()).isTrue();
    }
    assertThat(ids(search("minRating=4"))).isEmpty();
    assertThat(rating(search("sort=RATING"), 1)).isEqualTo("null");
  }

  private UUID named(String suffix, PlaceCategory... categories) {
    var id = place(categories.length == 0 ? new PlaceCategory[] {PlaceCategory.CAFE} : categories);
    jdbc.update("update places set name = ? where id = ?", tag + " " + suffix, id);
    return id;
  }

  /** Ghi thẳng tổng; điểm hiện ra và rank do database tính như khi ghi qua API. */
  private UUID rated(String suffix, int reviews, int levelSum, PlaceCategory... categories) {
    var id = named(suffix, categories);
    jdbc.update(
        "insert into place_ratings (place_id, review_count, level_sum) values (?, ?, ?)",
        id,
        reviews,
        levelSum);
    return id;
  }

  private JsonNode search(String query) {
    return get("/api/places?q=" + tag + "&" + query);
  }

  private JsonNode get(String path) {
    var response = call("GET", path, null);
    assertThat(response.statusCode()).as(path).isEqualTo(200);
    return body(response);
  }

  private static List<UUID> ids(JsonNode page) {
    var ids = new ArrayList<UUID>();
    page.path("items").forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
    return ids;
  }

  private static String rating(JsonNode page, int index) {
    return page.path("items").get(index).path("rating").toString();
  }
}
