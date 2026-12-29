package vt.voyager.place_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import vt.voyager.place_service.domain.exception.ContributorLockedException;
import vt.voyager.place_service.domain.exception.ReviewLimitException;
import vt.voyager.place_service.domain.value.UserId;

/** Người viết nhìn từ place-service: có đang bị khoá không, đã viết mấy lượt trong 24 giờ. */
public class Contributor {
  private static final int LIMIT = 10;
  private static final Duration WINDOW = Duration.ofHours(24);

  private final UserId id;
  private final List<Instant> sends;
  private boolean locked;

  public Contributor(UserId id, boolean locked, List<Instant> sends) {
    this.id = id;
    this.locked = locked;
    this.sends = new ArrayList<>(sends);
  }

  public void requireActive() {
    if (locked) {
      throw new ContributorLockedException();
    }
  }

  /** Tính một lượt viết mới; sửa không tính, xoá không trả lại lượt (D21). */
  public void send(Instant now) {
    requireActive();
    sends.removeIf(sent -> !sent.isAfter(now.minus(WINDOW)));
    if (sends.size() >= LIMIT) {
      var oldest = sends.stream().min(Instant::compareTo).orElseThrow();
      throw new ReviewLimitException(oldest.plus(WINDOW));
    }
    sends.add(now);
  }

  public void lock() {
    locked = true;
  }

  public void unlock() {
    locked = false;
  }

  public UserId id() {
    return id;
  }

  public boolean locked() {
    return locked;
  }

  public List<Instant> sends() {
    return List.copyOf(sends);
  }
}
