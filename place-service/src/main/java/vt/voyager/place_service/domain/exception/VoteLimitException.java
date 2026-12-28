package vt.voyager.place_service.domain.exception;

import java.time.Instant;

public class VoteLimitException extends RuntimeException {
  private final Instant retryAt;

  public VoteLimitException(Instant retryAt) {
    super("Bạn bấm quá nhanh, hãy thử lại sau");
    this.retryAt = retryAt;
  }

  public Instant retryAt() {
    return retryAt;
  }
}
