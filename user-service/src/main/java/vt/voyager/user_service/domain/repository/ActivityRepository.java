package vt.voyager.user_service.domain.repository;

import java.time.Instant;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.UserId;

/** Chỉ ghi thêm. */
public interface ActivityRepository {
  void append(UserId userId, ActivityType type, Instant occurredAt);
}
