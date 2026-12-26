package vt.voyager.community_service.domain.exception;

import java.time.Instant;

public class SearchLimitException extends RuntimeException {
  private final Instant retryAt;

  public SearchLimitException(Instant retryAt) {
    super("Bạn đang tìm quá nhanh");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
