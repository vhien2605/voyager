package vt.voyager.place_service.domain.repository;

import vt.voyager.place_service.domain.aggregate.PlaceRating;
import vt.voyager.place_service.domain.value.PlaceId;

public interface PlaceRatingRepository {
  PlaceRating find(PlaceId placeId);

  /** Tạo dòng điểm nếu chưa có rồi khoá tới hết giao dịch; luôn khoá sau cùng. */
  PlaceRating lock(PlaceId placeId);

  void save(PlaceRating rating);
}
