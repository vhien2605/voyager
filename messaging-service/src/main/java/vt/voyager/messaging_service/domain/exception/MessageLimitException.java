package vt.voyager.messaging_service.domain.exception;

import java.time.Instant;

public class MessageLimitException extends RuntimeException {
  private final Instant retryAt;

  public MessageLimitException(Instant retryAt) {
    super("Bạn đang gửi quá nhanh");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
