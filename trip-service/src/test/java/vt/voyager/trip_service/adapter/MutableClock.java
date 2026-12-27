package vt.voyager.trip_service.adapter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Giờ thật cộng một độ lệch do test đặt; hoặc đứng yên tại một mốc. */
public class MutableClock extends Clock {
  private volatile Duration offset = Duration.ZERO;
  private volatile Instant pinned;

  public synchronized void advance(Duration step) {
    offset = offset.plus(step);
  }

  public void pin(Instant at) {
    pinned = at;
  }

  public void reset() {
    offset = Duration.ZERO;
    pinned = null;
  }

  @Override
  public Instant instant() {
    var at = pinned;
    return at != null ? at : Instant.now().plus(offset);
  }

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    return this;
  }
}
