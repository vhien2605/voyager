package vt.voyager.community_service.domain.value;

import java.time.Duration;

/** Một người làm tối đa {@code max} lần mỗi loại việc trong bất kỳ {@code window} nào. */
public enum ActionLimit {
  COMMENT(30),
  REACTION(60),
  SEARCH(60),
  /** Gợi ý khi gõ và tab Hashtag dùng chung. */
  SUGGEST(120);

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
