package vt.voyager.place_service.application.port.inbound;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import vt.voyager.place_service.application.dto.AuthorReviewCriteria;
import vt.voyager.place_service.application.dto.AuthorReviews;
import vt.voyager.place_service.application.dto.RatingView;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewPage;
import vt.voyager.place_service.application.dto.Viewer;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.Person;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

public interface ReviewQueryInPort {
  RatingView rating(PlaceId placeId);

  /** {@code viewer} là null khi đọc như khách. */
  ReviewPage list(ReviewCriteria criteria, Viewer viewer);

  /**
   * Tab Đánh giá ở hồ sơ.
   *
   * @throws vt.voyager.place_service.domain.exception.ProfileUnavailableException khi người xem không xem được hồ sơ
   */
  AuthorReviews listByAuthor(AuthorReviewCriteria criteria, UserId viewer);

  /** Lựa chọn hữu ích của người xem trên các đánh giá đã cho; chưa bấm thì không có khoá. */
  Map<ReviewId, HelpfulChoice> votes(UserId viewer, Collection<ReviewId> reviews);

  Optional<Review> mine(UserId author, PlaceId placeId);

  /** Rỗng khi chưa hỏi được tên. */
  Optional<Person> author(UserId author);
}
