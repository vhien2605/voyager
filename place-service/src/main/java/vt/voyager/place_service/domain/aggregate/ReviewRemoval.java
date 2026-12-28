package vt.voyager.place_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Một lần kiểm duyệt viên gỡ đánh giá: ai, lúc nào, của ai, ở đâu. Không giữ nội dung (D20). */
public record ReviewRemoval(
    UUID id,
    ReviewId reviewId,
    PlaceId placeId,
    UserId moderator,
    UserId author,
    Instant removedAt) {

  public static ReviewRemoval of(Review review, UserId moderator, Instant now) {
    return new ReviewRemoval(
        UUID.randomUUID(), review.id(), review.placeId(), moderator, review.authorId(), now);
  }

  /** Tự gỡ đánh giá của mình thì không cần chuông. */
  public boolean tellsAuthor() {
    return !moderator.equals(author);
  }
}
