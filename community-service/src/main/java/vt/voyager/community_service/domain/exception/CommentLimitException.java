package vt.voyager.community_service.domain.exception;

import java.time.Instant;

public class CommentLimitException extends RuntimeException {
  private final Instant retryAt;

  public CommentLimitException(Instant retryAt) {
    super("Bạn đang bình luận quá nhanh");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
