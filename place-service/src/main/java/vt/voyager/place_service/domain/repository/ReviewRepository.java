package vt.voyager.place_service.domain.repository;

import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

public interface ReviewRepository {
  Optional<Review> findById(ReviewId id);

  Optional<Review> findByPlaceAndAuthor(PlaceId placeId, UserId authorId);

  /** Tải và khoá dòng tới hết giao dịch. */
  Optional<Review> lock(ReviewId id);

  void add(Review review);

  void save(Review review);

  void delete(ReviewId id);
}
