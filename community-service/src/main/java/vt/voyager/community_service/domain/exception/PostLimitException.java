package vt.voyager.community_service.domain.exception;

import java.time.Instant;

public class PostLimitException extends RuntimeException {
  private final Instant retryAt;

  public PostLimitException(Instant retryAt) {
    super("Đã đăng quá nhiều bài trong 24 giờ");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
