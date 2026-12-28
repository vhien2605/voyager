package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-002: viết đánh giá (US-001). */
class ReviewWriteIntegrationTest extends ReviewTestSupport {

  @Test
  void caMuoiLoaiDiaDiemVietDuocDungBoVaDocLaiNgay() {
    var sets =
        Map.of(
            PlaceCategory.HOTEL, HOTEL,
            PlaceCategory.RESTAURANT, DINING,
            PlaceCategory.CAFE, DINING,
            PlaceCategory.MARKET, MARKET,
            PlaceCategory.BEACH, OUTDOOR,
            PlaceCategory.NATURE, OUTDOOR,
            PlaceCategory.ATTRACTION, SIGHT,
            PlaceCategory.CULTURE, SIGHT,
            PlaceCategory.ENTERTAINMENT, SIGHT,
            PlaceCategory.VILLAGE, SIGHT);
    var me = member();
    sets.forEach(
        (category, set) -> {
          var place = place(category);
          CLOCK.advance(Duration.ofHours(25));
          var created = post(me, draft(place, set, 4));
          assertThat(created.statusCode()).isEqualTo(201);
          var scores = body(created).path("scores");
          assertThat(scores.size()).isEqualTo(set.criteria().size());
          for (int i = 0; i < set.criteria().size(); i++) {
            assertThat(scores.get(i).path("code").asString())
                .isEqualTo(set.criteria().get(i).name());
            assertThat(scores.get(i).path("stars").asInt()).isEqualTo(4);
          }
          assertThat(body(mine(me, place)).path("review")).isEqualTo(body(created));
          var rating = body(call("GET", "/api/places/" + place + "/rating", null));
          assertThat(rating.path("average").asDouble()).isEqualTo(4.0);
          assertThat(rating.path("count").asInt()).isEqualTo(1);
          assertThat(rating.path("criteria").size()).isEqualTo(set.criteria().size());
          assertRatingMatchesReviews(place);
        });
  }

  @Test
  void jsonDungKieuCuaGiaoDien() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var body = draft(place, HOTEL, 5, 4, 4, 5);
    body.put("comment", "  Phòng sạch, gần biển  ");
    body.put("tags", List.of("RAINY_DAY", "QUIET"));
    body.put("visitedMonth", "2026-05");
    body.put("aiAllowed", false);

    var review = body(post(me, body));

    assertThat(review.path("id").asString()).isEqualTo(body.get("reviewId"));
    assertThat(review.path("version").asInt()).isZero();
    assertThat(review.path("author").isNull()).isTrue();
    assertThat(review.path("comment").asString()).isEqualTo("Phòng sạch, gần biển");
    assertThat(review.path("tags").toString()).isEqualTo("[\"QUIET\",\"RAINY_DAY\"]");
    assertThat(review.path("visitedMonth").asString()).isEqualTo("2026-05");
    assertThat(review.path("photos").size()).isZero();
    assertThat(review.path("helpfulCount").asInt()).isZero();
    assertThat(review.path("createdAt").asString()).endsWith("Z");
    Instant.parse(review.path("createdAt").asString());
    assertThat(review.path("editedAt").isNull()).isTrue();
    assertThat(review.path("aiAllowed").asBoolean()).isFalse();
    assertThat(
            jdbc.queryForObject(
                "select level from reviews where id = ?::uuid", Integer.class, body.get("reviewId")))
        .isEqualTo(90);
  }

  @Test
  void guiLaiCungMaKhongTruLuotKhongCongDiem() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var body = draft(place, HOTEL, 5);
    var created = post(me, body);

    var again = post(me, body);

    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again)).isEqualTo(body(created));
    assertThat(count("select count(*) from review_sends where contributor_id = ?", me.id())).isEqualTo(1);
    assertThat(count("select review_count from place_ratings where place_id = ?", place))
        .isEqualTo(1);
    assertThat(outcome(post(member(), body))).isEqualTo("409 CONFLICT");
    assertThat(outcome(post(me, draft(place, HOTEL, 1)))).isEqualTo("409 REVIEW_EXISTS");
    assertRatingMatchesReviews(place);
  }

  @Test
  void danhGiaThu11Trong24GioBiTuChoiVaXoaKhongTraLaiLuot() {
    var me = member();
    Instant first = null;
    UUID last = null;
    for (int i = 0; i < 10; i++) {
      var created = post(me, draft(place(PlaceCategory.HOTEL), HOTEL, 3));
      assertThat(created.statusCode()).isEqualTo(201);
      if (first == null) {
        first = Instant.parse(body(created).path("createdAt").asString());
      }
      last = UUID.fromString(body(created).path("id").asString());
    }
    assertThat(delete(me, last).statusCode()).isEqualTo(204);
    var place = place(PlaceCategory.HOTEL);

    var refused = post(me, draft(place, HOTEL, 3));

    assertThat(outcome(refused)).isEqualTo("429 REVIEW_LIMIT");
    assertThat(Instant.parse(body(refused).path("retryAt").asString()))
        .isEqualTo(first.plus(Duration.ofHours(24)));
    assertThat(count("select count(*) from reviews where place_id = ?", place)).isZero();
    assertRatingMatchesReviews(place);

    CLOCK.advance(Duration.ofHours(24));
    assertThat(post(me, draft(place, HOTEL, 3)).statusCode()).isEqualTo(201);
  }

  @Test
  void noiDungSaiBaoDungOVaKhongLuuGi() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    Map.<String, Object>of(
            "scores", Map.of("LOCATION", 5, "ROOM", 4, "SERVICE", 4),
            "comment", "quá ngắn",
            "tags", List.of("CHEAP"),
            "visitedMonth", "2999-01",
            "aiNoticeVersion", 0)
        .forEach(
            (field, value) -> {
              var body = draft(place, HOTEL, 5);
              body.put(field, value);
              var response = post(me, body);
              assertThat(outcome(response)).isEqualTo("400 VALIDATION_FAILED");
              assertThat(body(response).path("field").asString()).isEqualTo(field);
            });
    // Số lẻ và chữ không được tự đổi thành số sao.
    for (Object stars : Arrays.asList(4.5, "4", null)) {
      var body = draft(place, HOTEL, 5);
      @SuppressWarnings("unchecked")
      var scores = (Map<String, Object>) body.get("scores");
      scores.put("ROOM", stars);
      assertThat(body(post(me, body)).path("field").asString()).isEqualTo("scores");
    }
    var noChoice = draft(place, HOTEL, 5);
    noChoice.remove("aiAllowed");
    assertThat(body(post(me, noChoice)).path("field").asString()).isEqualTo("aiAllowed");
    var noId = draft(place, HOTEL, 5);
    noId.remove("reviewId");
    var missing = post(me, noId);
    assertThat(outcome(missing)).isEqualTo("400 VALIDATION_FAILED");
    assertThat(body(missing).path("field").asString()).isEqualTo("reviewId");
    assertThat(outcome(send("POST", "/api/reviews", me.token(), "{")))
        .isEqualTo("400 VALIDATION_FAILED");
    var photo = draft(place, HOTEL, 5);
    photo.put("photoIds", List.of(UUID.randomUUID().toString()));
    assertThat(outcome(post(me, photo))).isEqualTo("409 UPLOAD_MISSING");

    assertThat(count("select count(*) from reviews where author_id = ?", me.id())).isZero();
    assertThat(count("select count(*) from review_sends where contributor_id = ?", me.id())).isZero();
    assertThat(body(mine(me, place)).path("review").isNull()).isTrue();
  }

  @Test
  void diaDiemKhongCoThi404VaKhongTokenThi401() {
    var me = member();
    var unknown = UUID.randomUUID();

    assertThat(outcome(post(me, draft(unknown, CriteriaSet.HOTEL, 5))))
        .isEqualTo("404 PLACE_NOT_FOUND");
    assertThat(outcome(mine(me, unknown))).isEqualTo("404 PLACE_NOT_FOUND");
    assertThat(outcome(call("GET", "/api/places/" + unknown + "/rating", null)))
        .isEqualTo("404 PLACE_NOT_FOUND");
    assertThat(outcome(send("POST", "/api/reviews", null, "{}"))).isEqualTo("401 UNAUTHENTICATED");
  }

  @Test
  void chuaCoDanhGiaThiDiemLaNullNhungDuTieuChi() {
    var rating = body(call("GET", "/api/places/" + place(PlaceCategory.MARKET) + "/rating", null));

    assertThat(rating.path("average").isNull()).isTrue();
    assertThat(rating.path("count").asInt()).isZero();
    assertThat(rating.path("criteria").size()).isEqualTo(5);
    assertThat(rating.path("criteria").get(1).path("code").asString()).isEqualTo("GOODS");
    assertThat(rating.path("criteria").get(1).path("average").isNull()).isTrue();
  }

  @Test
  void taiKhoanDangBiKhoaThiMoiThaoTacGhiTra403() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var id = body(post(me, draft(place, HOTEL, 5))).path("id").asString();
    jdbc.update("update contributors set locked = true where contributor_id = ?", me.id());

    assertThat(outcome(post(me, draft(place(PlaceCategory.HOTEL), HOTEL, 5))))
        .isEqualTo("403 FORBIDDEN");
    assertThat(outcome(put(me, id, edit(0, HOTEL, 1)))).isEqualTo("403 FORBIDDEN");
    assertThat(
            outcome(
                send(
                    "PUT",
                    "/api/reviews/" + id + "/ai-choice",
                    me.token(),
                    "{\"aiAllowed\":false,\"aiNoticeVersion\":1}")))
        .isEqualTo("403 FORBIDDEN");
    assertThat(outcome(delete(me, id))).isEqualTo("403 FORBIDDEN");
    assertRatingMatchesReviews(place);
  }
}
