package vt.voyager.community_service.domain.exception;

import java.time.Instant;

public class ReactionLimitException extends RuntimeException {
  private final Instant retryAt;

  public ReactionLimitException(Instant retryAt) {
    super("Bạn đang bày tỏ cảm xúc quá nhanh");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
