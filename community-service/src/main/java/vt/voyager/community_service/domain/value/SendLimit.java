package vt.voyager.community_service.domain.value;

import java.time.Duration;

/** Một người gửi tối đa {@code MAX} lần trong bất kỳ {@code WINDOW} nào. */
public final class SendLimit {
  public static final int MAX = 60;
  public static final Duration WINDOW = Duration.ofSeconds(60);

  private SendLimit() {}
}
