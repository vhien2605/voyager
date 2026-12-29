package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.place_service.domain.CriteriaSetTest.scores;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.exception.NotReviewAuthorException;
import vt.voyager.place_service.domain.exception.VersionConflictException;
import vt.voyager.place_service.domain.value.AiChoice;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewComment;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.ReviewTag;
import vt.voyager.place_service.domain.value.ReviewTags;
import vt.voyager.place_service.domain.value.UserId;
import vt.voyager.place_service.domain.value.VisitMonth;

/** TC-001: giới hạn nội dung D2, D6, D7 viết tay. */
class ReviewTest {
  // 17 giờ 30 ngày 31-12 giờ UTC đã là tháng 1 năm 2027 theo giờ Việt Nam.
  static final Instant NOW = Instant.parse("2026-12-31T17:30:00Z");

  @Test
  void nhanXetTu10Toi2000KyTuSauKhiBoKhoangTrang() {
    assertThat(new ReviewComment("  " + "a".repeat(10) + "\n ").value()).hasSize(10);
    new ReviewComment("a".repeat(2000));
    // Một ký tự ngoài BMP vẫn là một ký tự.
    new ReviewComment("\uD83D\uDE00".repeat(2000));
    for (String bad :
        new String[] {null, "", "a".repeat(9), " " + "a".repeat(9) + " ", "a".repeat(2001), "abc\u0000defghij"}) {
      invalid("comment", () -> new ReviewComment(bad));
    }
  }

  @Test
  void toiDa5TheKhongTrungKhongMaLaXepTheoThuTuD6() {
    assertThat(ReviewTags.of(List.of("RAINY_DAY", "QUIET")).values())
        .containsExactly(ReviewTag.QUIET, ReviewTag.RAINY_DAY);
    assertThat(ReviewTags.of(null).values()).isEmpty();
    ReviewTags.of(List.of("QUIET", "LIVELY", "GOOD_VIEW", "FAMILY", "SOLO"));
    invalid("tags", () -> ReviewTags.of(List.of("QUIET", "LIVELY", "GOOD_VIEW", "FAMILY", "SOLO", "COUPLE")));
    invalid("tags", () -> ReviewTags.of(List.of("QUIET", "QUIET")));
    invalid("tags", () -> ReviewTags.of(List.of("CHEAP")));
    invalid("tags", () -> ReviewTags.of(java.util.Arrays.asList((String) null)));
  }

  @Test
  void thangDiTuMuoiNamTruocToiThangNayTheoGioVietNam() {
    assertThat(VisitMonth.parse("2027-01", NOW).value()).isEqualTo(YearMonth.of(2027, 1));
    assertThat(VisitMonth.parse("2017-01", NOW).value()).isEqualTo(YearMonth.of(2017, 1));
    assertThat(VisitMonth.parse(null, NOW)).isNull();
    for (String bad : new String[] {"2027-02", "2016-12", "2026-13", "2026-1", "", "abc", "+2026-01"}) {
      invalid("visitedMonth", () -> VisitMonth.parse(bad, NOW));
    }
  }

  @Test
  void luaChonChoAiCanDuPhienBanCauBao() {
    assertThat(AiChoice.of(false, 1, NOW).allowed()).isFalse();
    invalid("aiAllowed", () -> AiChoice.of(null, 1, NOW));
    invalid("aiNoticeVersion", () -> AiChoice.of(true, null, NOW));
    invalid("aiNoticeVersion", () -> AiChoice.of(true, 0, NOW));
  }

  @Test
  void chiTacGiaSuaDungVersionVaCoGioSua() {
    var author = new UserId(UUID.randomUUID());
    var review = review(author);
    var stranger = new UserId(UUID.randomUUID());
    var next = scores(CriteriaSet.HOTEL, 1, 1, 1, 1);
    var comment = new ReviewComment("Đã đi lại lần hai");

    assertThatThrownBy(() -> review.edit(stranger, 0, next, comment, ReviewTags.of(null), null, NOW))
        .isInstanceOf(NotReviewAuthorException.class);
    assertThatThrownBy(() -> review.edit(author, 1, next, comment, ReviewTags.of(null), null, NOW))
        .isInstanceOf(VersionConflictException.class);
    assertThat(review.editedAt()).isNull();

    var later = NOW.plusSeconds(60);
    review.edit(author, 0, next, comment, ReviewTags.of(null), null, later);
    assertThat(review.version()).isEqualTo(1);
    assertThat(review.editedAt()).isEqualTo(later);
    assertThat(review.scores()).isEqualTo(next);
    assertThat(review.comment()).isEqualTo(comment);
  }

  @Test
  void doiLuaChonAiKhongPhaiLaSuaNoiDung() {
    var author = new UserId(UUID.randomUUID());
    var review = review(author);
    var choice = AiChoice.of(false, 2, NOW.plusSeconds(5));

    assertThatThrownBy(() -> review.chooseAi(new UserId(UUID.randomUUID()), choice))
        .isInstanceOf(NotReviewAuthorException.class);
    review.chooseAi(author, choice);
    assertThat(review.aiChoice()).isEqualTo(choice);
    assertThat(review.version()).isZero();
    assertThat(review.editedAt()).isNull();
  }

  @Test
  void anVaHienLai() {
    var review = review(new UserId(UUID.randomUUID()));
    assertThat(review.hidden()).isFalse();
    review.hide();
    assertThat(review.hidden()).isTrue();
    review.show();
    assertThat(review.hidden()).isFalse();
  }

  private static Review review(UserId author) {
    return Review.write(
        new ReviewId(UUID.randomUUID()),
        new PlaceId(UUID.randomUUID()),
        author,
        scores(CriteriaSet.HOTEL, 5, 4, 4, 5),
        new ReviewComment("Phòng sạch, gần biển"),
        ReviewTags.of(null),
        null,
        AiChoice.of(true, 1, NOW),
        NOW);
  }

  private static void invalid(String field, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            InvalidReviewException.class, e -> assertThat(e.field()).isEqualTo(field));
  }
}
