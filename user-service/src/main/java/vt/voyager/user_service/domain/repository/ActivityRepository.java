package vt.voyager.user_service.domain.repository;

import java.time.Instant;
import java.util.List;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.Activity;
import vt.voyager.user_service.domain.value.ActivityPage;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.UserId;

/** Chỉ ghi thêm. */
public interface ActivityRepository {
  void append(UserId userId, ActivityType type, Instant occurredAt);

  /** Bỏ qua nếu đã ghi, hoặc nếu người đó chưa có hồ sơ. */
  void appendOnce(AccountEvent event);

  /** Như {@link #appendOnce}, cả lô trong một giao dịch. */
  void appendAllOnce(List<AccountEvent> events);

  /** Mới nhất trước. */
  List<Activity> latest(UserId userId, int limit);

  /** Trang {@code page} tính từ 0, mới nhất trước. */
  ActivityPage page(UserId userId, int page, int size);
}
