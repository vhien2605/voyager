package vt.voyager.user_service.domain.exception;

import java.time.Instant;

public class SearchLimitException extends RuntimeException {
  private final Instant retryAt;

  public SearchLimitException(Instant retryAt) {
    super("Bạn đã tìm quá nhiều lần trong một phút");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
