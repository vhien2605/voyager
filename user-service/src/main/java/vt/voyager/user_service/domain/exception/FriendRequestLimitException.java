package vt.voyager.user_service.domain.exception;

import java.time.Instant;

public class FriendRequestLimitException extends RuntimeException {
  private final Instant retryAt;

  public FriendRequestLimitException(Instant retryAt) {
    super("Bạn đã gửi quá nhiều lời mời trong 24 giờ");
    this.retryAt = retryAt;
  }

  public Instant getRetryAt() {
    return retryAt;
  }
}
