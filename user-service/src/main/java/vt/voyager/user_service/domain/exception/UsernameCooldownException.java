package vt.voyager.user_service.domain.exception;

import java.time.Instant;

public class UsernameCooldownException extends RuntimeException {
  private final Instant availableAt;

  public UsernameCooldownException(Instant availableAt) {
    super("Chưa đủ 30 ngày từ lần đổi tên trước");
    this.availableAt = availableAt;
  }

  public Instant getAvailableAt() {
    return availableAt;
  }
}
