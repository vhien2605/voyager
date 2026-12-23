package vt.voyager.notification_service.adapter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Giờ thật cộng một độ lệch do test đặt. */
class MutableClock extends Clock {
  /** Trước khi service khởi động xong. */
  final Instant born = Instant.now();

  private volatile Duration offset = Duration.ZERO;

  synchronized void advance(Duration step) {
    offset = offset.plus(step);
  }

  /** Đặt giờ về ngay lúc service vừa khởi động. */
  void rewindToStartup() {
    offset = Duration.between(Instant.now(), born.plusSeconds(1));
  }

  void reset() {
    offset = Duration.ZERO;
  }

  @Override
  public Instant instant() {
    return Instant.now().plus(offset);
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
