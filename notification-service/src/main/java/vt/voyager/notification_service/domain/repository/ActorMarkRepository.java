package vt.voyager.notification_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import vt.voyager.notification_service.domain.value.UserId;

/** Dấu vết để event cảm xúc, bình luận tới muộn không dựng lại thứ đã bỏ. */
public interface ActorMarkRepository {
  /** Trả false nếu đã thấy revision này hoặc mới hơn. */
  boolean advance(String place, UserId actor, long revision, Instant at);

  void markDeleted(Collection<UUID> causes, Instant at);

  boolean isDeleted(UUID cause);

  void purge(Instant before);
}
