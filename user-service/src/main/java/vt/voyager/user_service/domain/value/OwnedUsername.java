package vt.voyager.user_service.domain.value;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import vt.voyager.user_service.domain.exception.UsernameCooldownException;

/** Tên đang dùng và lần đổi gần nhất; {@code changedAt} trống khi còn là tên tự sinh. */
public record OwnedUsername(Username username, Instant changedAt) {
  /** Vừa là thời gian chờ giữa hai lần đổi, vừa là thời gian giữ tên cũ. */
  public static final Duration HOLD = Duration.ofDays(30);

  /** Thời điểm đổi được, trống nếu đổi được ngay. */
  public Optional<Instant> changeableAt(Instant now) {
    return Optional.ofNullable(changedAt).map(at -> at.plus(HOLD)).filter(at -> at.isAfter(now));
  }

  public void requireChangeable(Instant now) {
    changeableAt(now)
        .ifPresent(
            at -> {
              throw new UsernameCooldownException(at);
            });
  }
}
