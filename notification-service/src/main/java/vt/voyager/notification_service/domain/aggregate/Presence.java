package vt.voyager.notification_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import vt.voyager.notification_service.domain.value.UserId;

/**
 * Ai đang online, và mỗi người đang được báo là thấy ai online. Giữ trong bộ nhớ vì chỉ có một
 * instance; giờ do người gọi đưa vào.
 */
public class Presence {
  private static final Duration GRACE = Duration.ofSeconds(30);

  /** Có mặt là online; giá trị null khi còn kết nối, không thì là hạn chờ nối lại. */
  private final Map<UserId, Instant> online = new HashMap<>();

  /** Tập này không được thiếu người nào mà một tab còn hiện chấm xanh. */
  private final Map<UserId, Set<UserId>> seen = new HashMap<>();

  /**
   * Khớp lại với sổ kết nối; {@code connected} được đọc trong khoá nên gọi theo thứ tự nào cũng ra
   * đúng thực tế. Trả true nếu vừa từ offline thành online.
   */
  public synchronized boolean sync(UserId user, BooleanSupplier connected, Instant now) {
    if (connected.getAsBoolean()) {
      boolean arrived = !online.containsKey(user);
      online.put(user, null);
      return arrived;
    }
    if (online.containsKey(user) && online.get(user) == null) {
      online.put(user, now.plus(GRACE));
    }
    return false;
  }

  /** Phiên cuối bị thu hồi: offline ngay. Trả true nếu trước đó đang online. */
  public synchronized boolean revoke(UserId user, BooleanSupplier connected) {
    if (connected.getAsBoolean() || !online.containsKey(user)) {
      return false;
    }
    online.remove(user);
    return true;
  }

  /** Trả về những người vừa hết hạn chờ; kết nối mất mà không ai báo cũng được tính từ đây. */
  public synchronized List<UserId> expire(Predicate<UserId> connected, Instant now) {
    var gone = new ArrayList<UserId>();
    var entries = online.entrySet().iterator();
    while (entries.hasNext()) {
      var entry = entries.next();
      if (connected.test(entry.getKey())) {
        entry.setValue(null);
      } else if (entry.getValue() == null) {
        entry.setValue(now.plus(GRACE));
      } else if (!now.isBefore(entry.getValue())) {
        gone.add(entry.getKey());
        entries.remove();
      }
    }
    return gone;
  }

  public synchronized boolean isOnline(UserId user) {
    return online.containsKey(user);
  }

  public synchronized void see(UserId viewer, UserId subject) {
    seen.computeIfAbsent(viewer, key -> new HashSet<>()).add(subject);
  }

  /** Trả true nếu người xem đang được báo là người kia online. */
  public synchronized boolean unsee(UserId viewer, UserId subject) {
    var subjects = seen.get(viewer);
    return subjects != null && subjects.remove(subject);
  }

  /** Mọi tab vừa được thay toàn bộ trạng thái. */
  public synchronized void seeOnly(UserId viewer, Set<UserId> subjects) {
    seen.put(viewer, new HashSet<>(subjects));
  }

  public synchronized void forget(UserId viewer) {
    seen.remove(viewer);
  }

  public synchronized Set<UserId> viewersOf(UserId subject) {
    var viewers = new HashSet<UserId>();
    seen.forEach(
        (viewer, subjects) -> {
          if (subjects.contains(subject)) {
            viewers.add(viewer);
          }
        });
    return viewers;
  }
}
