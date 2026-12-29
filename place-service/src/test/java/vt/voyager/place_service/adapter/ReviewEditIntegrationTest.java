package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.DINING;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-009: sửa, xoá, lựa chọn cho AI (US-003, US-009). */
class ReviewEditIntegrationTest extends ReviewTestSupport {

  private String write(Member me, UUID place) {
    var created = post(me, draft(place, HOTEL, 5, 4, 4, 5));
    assertThat(created.statusCode()).isEqualTo(201);
    return body(created).path("id").asString();
  }

  @Test
  void suaThayNoiDungGiuLuotHuuIchVaCoGioSua() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var id = write(me, place);
    jdbc.update("update reviews set helpful_yes = 3, helpful_no = 1 where id = ?::uuid", id);
    CLOCK.advance(Duration.ofMinutes(5));
    var next = edit(0, HOTEL, 3, 3, 4, 4);
    next.put("comment", "Lần này phòng xuống cấp");
    next.put("tags", List.of("QUIET"));
    next.put("visitedMonth", "2026-11");

    var response = put(me, id, next);

    assertThat(response.statusCode()).isEqualTo(200);
    var review = body(response);
    assertThat(review.path("version").asInt()).isEqualTo(1);
    assertThat(review.path("helpfulCount").asInt()).isEqualTo(3);
    assertThat(review.path("editedAt").isNull()).isFalse();
    assertThat(review.path("comment").asString()).isEqualTo("Lần này phòng xuống cấp");
    assertThat(body(mine(me, place)).path("review")).isEqualTo(review);
    assertThat(
            count(
                "select count(*) from reviews where id = ?::uuid and sorted_at = edited_at"
                    + " and helpful_score = 2 and level = 70",
                id))
        .isEqualTo(1);
    assertRatingMatchesReviews(place);
  }

  @Test
  void versionCuThiKhongGhiDe() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var id = write(me, place);
    assertThat(put(me, id, edit(0, HOTEL, 3)).statusCode()).isEqualTo(200);

    assertThat(outcome(put(me, id, edit(0, HOTEL, 1)))).isEqualTo("409 VERSION_CONFLICT");

    assertThat(body(mine(me, place)).path("review").path("scores").get(0).path("stars").asInt())
        .isEqualTo(3);
    assertRatingMatchesReviews(place);
  }

  @Test
  void diaDiemDoiLoaiThiSuaPhaiChamTheoBoHienTai() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var id = write(me, place);
    categorise(place, PlaceCategory.CAFE);

    var old = put(me, id, edit(0, HOTEL, 5));
    assertThat(outcome(old)).isEqualTo("400 VALIDATION_FAILED");
    assertThat(body(old).path("field").asString()).isEqualTo("scores");
    assertThat(put(me, id, edit(0, DINING, 2)).statusCode()).isEqualTo(200);

    assertRatingMatchesReviews(place);
  }

  @Test
  void nguoiKhacGoiThangBiTuChoi() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var id = write(me, place);
    var other = member();

    assertThat(outcome(put(other, id, edit(0, HOTEL, 1)))).isEqualTo("403 NOT_REVIEW_AUTHOR");
    assertThat(outcome(delete(other, id))).isEqualTo("403 NOT_REVIEW_AUTHOR");
    assertThat(outcome(aiChoice(other, id, "{\"aiAllowed\":false,\"aiNoticeVersion\":1}")))
        .isEqualTo("403 NOT_REVIEW_AUTHOR");
    assertThat(body(mine(me, place)).path("review").path("version").asInt()).isZero();
    assertRatingMatchesReviews(place);
  }

  @Test
  void doiLuaChonAiKhongDoiVersionVaThuTu() {
    var me = member();
    var id = write(me, place(PlaceCategory.HOTEL));
    var before =
        jdbc.queryForMap("select version, sorted_at, ai_chosen_at from reviews where id = ?::uuid", id);
    CLOCK.advance(Duration.ofMinutes(5));

    var response = aiChoice(me, id, "{\"aiAllowed\":false,\"aiNoticeVersion\":2}");

    assertThat(response.statusCode()).isEqualTo(204);
    var after =
        jdbc.queryForMap(
            "select version, sorted_at, ai_chosen_at, ai_allowed, ai_notice_version, edited_at"
                + " from reviews where id = ?::uuid",
            id);
    assertThat(after.get("version")).isEqualTo(before.get("version"));
    assertThat(after.get("sorted_at")).isEqualTo(before.get("sorted_at"));
    assertThat(after.get("ai_chosen_at")).isNotEqualTo(before.get("ai_chosen_at"));
    assertThat(after.get("ai_allowed")).isEqualTo(false);
    assertThat(after.get("ai_notice_version")).isEqualTo(2);
    assertThat(after.get("edited_at")).isNull();

    var missing = aiChoice(me, id, "{\"aiAllowed\":true}");
    assertThat(outcome(missing)).isEqualTo("400 VALIDATION_FAILED");
    assertThat(body(missing).path("field").asString()).isEqualTo("aiNoticeVersion");
  }

  @Test
  void xoaLaXoaThatVaVietLaiDuoc() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var id = write(me, place);

    assertThat(delete(me, id).statusCode()).isEqualTo(204);

    assertThat(count("select count(*) from reviews where id = ?::uuid", id)).isZero();
    assertThat(count("select count(*) from review_scores where review_id = ?::uuid", id)).isZero();
    assertThat(count("select count(*) from place_criterion_ratings where place_id = ?", place))
        .isZero();
    assertRatingMatchesReviews(place);
    // Lượt đã dùng không được trả lại.
    assertThat(count("select count(*) from review_sends where contributor_id = ?", me.id())).isEqualTo(1);
    var gone = delete(me, id);
    assertThat(outcome(gone)).isEqualTo("404 REVIEW_UNAVAILABLE");
    assertThat(body(gone).path("instance").asString()).isEqualTo("/api/reviews");
    assertThat(outcome(put(me, id, edit(0, HOTEL, 1)))).isEqualTo("404 REVIEW_UNAVAILABLE");
    assertThat(outcome(aiChoice(me, id, "{\"aiAllowed\":true,\"aiNoticeVersion\":1}")))
        .isEqualTo("404 REVIEW_UNAVAILABLE");

    write(me, place);
    assertThat(count("select count(*) from review_sends where contributor_id = ?", me.id())).isEqualTo(2);
    assertRatingMatchesReviews(place);
  }

  private java.net.http.HttpResponse<String> aiChoice(Member me, String id, String body) {
    return send("PUT", "/api/reviews/" + id + "/ai-choice", me.token(), body);
  }
}
