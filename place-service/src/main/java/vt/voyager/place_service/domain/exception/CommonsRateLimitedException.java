package vt.voyager.place_service.domain.exception;

import java.time.Duration;
import java.time.Instant;

/**
 * Commons trả 429 hoặc 503: không tính lượt (RULE-18). {@code Retry-After} là số giây ({@code
 * delay}) hoặc ngày giờ HTTP ({@code at}); cả hai {@code null} thì mặc định 60 giây.
 */
public class CommonsRateLimitedException extends RuntimeException {
  public static final Duration DEFAULT_DELAY = Duration.ofSeconds(60);
  private final Duration delay;
  private final Instant at;

  public CommonsRateLimitedException(int status, Duration delay, Instant at) {
    super("HTTP " + status);
    this.delay = delay;
    this.at = at;
  }

  /** Mốc được thử lại, không sớm hơn {@code now}. */
  public Instant retryAt(Instant now) {
    Instant next = at != null ? at : now.plus(delay != null ? delay : DEFAULT_DELAY);
    return next.isBefore(now) ? now : next;
  }
}
