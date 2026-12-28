package vt.voyager.place_service.application.usecase;

import java.util.List;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;

/**
 * Xoá hẳn một đánh giá đã khoá: ảnh, rồi đánh giá (lượt hữu ích xoá theo), rồi điểm. Tác giả xoá và
 * kiểm duyệt viên gỡ đi cùng đường này.
 */
final class ReviewDeletion {
  private ReviewDeletion() {}

  static void delete(
      Review review,
      ReviewRepository reviews,
      ReviewPhotoRepository photos,
      EventPublisherPort events,
      PlaceRatingRepository ratings) {
    PhotoRemoval.remove(photos, events, photos.lockForReview(review.id(), List.of()));
    reviews.delete(review.id());
    // Đánh giá đang ẩn đã được trừ khỏi điểm từ lúc ẩn.
    if (!review.hidden()) {
      var rating = ratings.lock(review.placeId());
      rating.remove(review.scores());
      ratings.save(rating);
    }
  }
}
