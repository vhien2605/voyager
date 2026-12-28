package vt.voyager.place_service.application.port.inbound;

import java.util.Optional;
import vt.voyager.place_service.application.dto.RatingView;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewPage;
import vt.voyager.place_service.application.dto.Viewer;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.Person;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.UserId;

public interface ReviewQueryInPort {
  RatingView rating(PlaceId placeId);

  /** {@code viewer} là null khi đọc như khách. */
  ReviewPage list(ReviewCriteria criteria, Viewer viewer);

  Optional<Review> mine(UserId author, PlaceId placeId);

  /** Rỗng khi chưa hỏi được tên. */
  Optional<Person> author(UserId author);
}
