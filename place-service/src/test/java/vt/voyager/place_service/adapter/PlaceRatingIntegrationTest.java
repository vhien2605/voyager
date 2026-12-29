package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-003: điểm luôn bằng kết quả tính lại từ đầu. Khoá, mở khoá tài khoản thêm ở task sau. */
class PlaceRatingIntegrationTest extends ReviewTestSupport {

  private record Written(Member author, String id, UUID place, long version) {}

  @Test
  void viDuCuaHaiDanhGiaKhachSan() {
    var place = place(PlaceCategory.HOTEL);
    post(member(), draft(place, HOTEL, 5, 4, 4, 5));
    post(member(), draft(place, HOTEL, 3, 3, 4, 4));

    var rating = body(call("GET", "/api/places/" + place + "/rating", null));

    assertThat(rating.path("average").asString()).isEqualTo("4.0");
    assertThat(rating.path("count").asInt()).isEqualTo(2);
    var averages = new ArrayList<String>();
    rating.path("criteria").forEach(c -> averages.add(c.path("average").asString()));
    assertThat(averages).containsExactly("4.0", "3.5", "4.0", "4.5");
    assertRatingMatchesReviews(place);
  }

  @Test
  void baTramThaoTacNgauNhienKhongLechLanNao() {
    var random = new Random(20261229);
    var categories =
        List.of(
            PlaceCategory.HOTEL,
            PlaceCategory.CAFE,
            PlaceCategory.MARKET,
            PlaceCategory.BEACH,
            PlaceCategory.CULTURE);
    var places = new ArrayList<UUID>();
    var sets = new ArrayList<CriteriaSet>();
    for (var category : categories.subList(0, 3)) {
      places.add(place(category));
      sets.add(CriteriaSet.of(List.of(category)));
    }
    var authors = new ArrayList<Member>();
    for (int i = 0; i < 8; i++) {
      authors.add(member());
    }
    var written = new ArrayList<Written>();

    for (int step = 0; step < 300; step++) {
      // Giãn thời gian để không chạm giới hạn 10 lượt mỗi ngày.
      CLOCK.advance(Duration.ofHours(3));
      int action = random.nextInt(10);
      int at = random.nextInt(places.size());
      UUID place = places.get(at);
      if (action < 4 || written.isEmpty()) {
        var author = authors.get(random.nextInt(authors.size()));
        var response = post(author, draft(place, sets.get(at), stars(random, sets.get(at))));
        if (response.statusCode() == 201) {
          written.add(new Written(author, body(response).path("id").asString(), place, 0));
        } else {
          assertThat(outcome(response)).isEqualTo("409 REVIEW_EXISTS");
        }
      } else if (action < 7) {
        int index = random.nextInt(written.size());
        var review = written.get(index);
        var set = sets.get(places.indexOf(review.place()));
        place = review.place();
        var response =
            put(review.author(), review.id(), edit(review.version(), set, stars(random, set)));
        assertThat(response.statusCode()).isEqualTo(200);
        written.set(
            index,
            new Written(review.author(), review.id(), place, review.version() + 1));
      } else if (action < 9) {
        var review = written.remove(random.nextInt(written.size()));
        place = review.place();
        assertThat(delete(review.author(), review.id()).statusCode()).isEqualTo(204);
      } else {
        var category = categories.get(random.nextInt(categories.size()));
        categorise(place, category);
        sets.set(at, CriteriaSet.of(List.of(category)));
      }
      assertRatingMatchesReviews(place);
    }

    for (var review : written) {
      assertThat(delete(review.author(), review.id()).statusCode()).isEqualTo(204);
    }
    for (var place : places) {
      assertRatingMatchesReviews(place);
      assertThat(body(call("GET", "/api/places/" + place + "/rating", null)).path("count").asInt())
          .isZero();
    }
  }

  private static int[] stars(Random random, CriteriaSet set) {
    return random.ints(set.criteria().size(), 1, 6).toArray();
  }
}
