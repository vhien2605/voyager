package vt.voyager.community_service.domain.exception;

import java.time.Instant;

public class SuggestLimitException extends RuntimeException {
  private final Instant retryAt;

  public SuggestLimitException(Instant retryAt) {
    super("Bạn đang tìm hashtag quá nhanh");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
