package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.CriteriaSetTest.scores;
import static vt.voyager.place_service.domain.value.Criterion.*;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.aggregate.PlaceRating;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.PlaceId;

/** TC-001: cộng, thay, bớt; ví dụ của US-002. */
class PlaceRatingTest {

  @Test
  void chuaCoDanhGiaThiKhongCoDiem() {
    var rating = PlaceRating.empty(new PlaceId(UUID.randomUUID()));
    assertThat(rating.average()).isNull();
    assertThat(rating.count()).isZero();
    assertThat(rating.average(LOCATION)).isNull();
  }

  @Test
  void congThayBot() {
    var rating = PlaceRating.empty(new PlaceId(UUID.randomUUID()));
    var first = scores(CriteriaSet.HOTEL, 5, 4, 4, 5);
    var second = scores(CriteriaSet.HOTEL, 3, 3, 4, 4);
    rating.add(first);
    rating.add(second);

    assertThat(rating.count()).isEqualTo(2);
    assertThat(rating.levelSum()).isEqualTo(160);
    assertThat(rating.average()).isEqualTo(new BigDecimal("4.0"));
    assertThat(rating.average(LOCATION)).isEqualTo(new BigDecimal("4.0"));
    assertThat(rating.average(ROOM)).isEqualTo(new BigDecimal("3.5"));
    assertThat(rating.average(SERVICE)).isEqualTo(new BigDecimal("4.0"));
    assertThat(rating.average(VALUE)).isEqualTo(new BigDecimal("4.5"));

    // Địa điểm đổi loại: bản sửa chấm theo bộ khác.
    rating.replace(second, scores(CriteriaSet.DINING, 5, 5, 5, 5, 5));
    assertThat(rating.count()).isEqualTo(2);
    assertThat(rating.levelSum()).isEqualTo(190);
    assertThat(rating.average(ROOM)).isEqualTo(new BigDecimal("4.0"));
    assertThat(rating.average(FOOD)).isEqualTo(new BigDecimal("5.0"));
    assertThat(rating.average(LOCATION)).isEqualTo(new BigDecimal("5.0"));

    rating.remove(first);
    assertThat(rating.average(ROOM)).isNull();
    rating.remove(scores(CriteriaSet.DINING, 5, 5, 5, 5, 5));
    assertThat(rating.average()).isNull();
    assertThat(rating.tallies()).isEmpty();
  }

  @Test
  void lamTronNuaThiLen() {
    var rating = PlaceRating.empty(new PlaceId(UUID.randomUUID()));
    // Mức 4,25 và 4,25: điểm 4,25 làm tròn lên 4,3.
    rating.add(scores(CriteriaSet.HOTEL, 5, 4, 4, 4));
    rating.add(scores(CriteriaSet.HOTEL, 4, 5, 4, 4));
    assertThat(rating.average()).isEqualTo(new BigDecimal("4.3"));
  }
}
