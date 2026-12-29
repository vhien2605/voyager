package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.port.inbound.ReviewModerationPort;
import vt.voyager.place_service.domain.aggregate.ReviewRemoval;
import vt.voyager.place_service.domain.event.ReviewRemoved;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.exception.ReviewUnavailableException;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;
import vt.voyager.place_service.domain.repository.ReviewRemovalRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Gỡ đánh giá (FR-016, FR-017). Vai trò và phiên đã kiểm ở chuỗi bảo mật. */
@RequiredArgsConstructor
public class ReviewModerationUseCase implements ReviewModerationPort {
  private final PlaceRepository places;
  private final ReviewRepository reviews;
  private final ReviewPhotoRepository photos;
  private final PlaceRatingRepository ratings;
  private final ReviewRemovalRepository removals;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public void remove(UserId moderator, ReviewId id, long seenVersion) {
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    review.requireVersion(seenVersion);
    var place = places.findById(review.placeId()).orElseThrow(PlaceNotFoundException::new);
    var removal = ReviewRemoval.of(review, moderator, clock.instant());
    ReviewDeletion.delete(review, reviews, photos, events, ratings);
    removals.add(removal);
    if (removal.tellsAuthor()) {
      events.publish(
          new ReviewRemoved(
              review.authorId().value(),
              review.placeId().value(),
              place.name(),
              review.createdAt()));
    }
  }
}
