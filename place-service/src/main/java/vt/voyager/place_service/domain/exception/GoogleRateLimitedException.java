package vt.voyager.place_service.domain.exception;

import java.time.Duration;
import java.time.Instant;

/** Google trả 429 hoặc 503: không tính lượt (RULE-18); mặc định đợi 60 giây. */
public class GoogleRateLimitedException extends RuntimeException {
  public static final Duration DEFAULT_DELAY = Duration.ofSeconds(60);
  private final Duration delay;
  private final Instant at;

  public GoogleRateLimitedException(int status, Duration delay, Instant at) {
    super("HTTP " + status);
    this.delay = delay;
    this.at = at;
  }

  public Instant retryAt(Instant now) {
    Instant next = at != null ? at : now.plus(delay != null ? delay : DEFAULT_DELAY);
    return next.isBefore(now) ? now : next;
  }
}
