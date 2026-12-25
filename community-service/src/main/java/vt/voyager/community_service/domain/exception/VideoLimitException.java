package vt.voyager.community_service.domain.exception;

import java.time.Instant;

public class VideoLimitException extends RuntimeException {
  private final Instant retryAt;

  public VideoLimitException(Instant retryAt) {
    super("Bạn đã dùng hết số video trong 24 giờ");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
