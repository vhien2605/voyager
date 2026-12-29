package vt.voyager.place_service.domain.exception;

import java.time.Instant;

/** D21: quá số đánh giá mới trong 24 giờ. */
public class ReviewLimitException extends RuntimeException {
  private final Instant retryAt;

  public ReviewLimitException(Instant retryAt) {
    super("Bạn đã viết đủ số đánh giá cho phép trong 24 giờ");
    this.retryAt = retryAt;
  }

  public Instant retryAt() {
    return retryAt;
  }
}
