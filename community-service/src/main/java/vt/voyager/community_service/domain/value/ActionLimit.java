package vt.voyager.community_service.domain.value;

import java.time.Duration;

/** Một người làm tối đa {@code max} lần mỗi loại việc trong bất kỳ {@code window} nào. */
public enum ActionLimit {
  MESSAGE(60),
  COMMENT(30),
  REACTION(60);

  private final int max;

  ActionLimit(int max) {
    this.max = max;
  }

  public int max() {
    return max;
  }

  public Duration window() {
    return Duration.ofSeconds(60);
  }
}
