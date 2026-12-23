package vt.voyager.notification_service.domain.repository;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.notification_service.domain.value.UserId;

/** Dấu vết để nhận ra event đến sai thứ tự. */
public interface SocialHistoryRepository {
  void closeRequest(UUID requestId, Instant at);

  boolean isClosed(UUID requestId);

  /** Mốc chỉ đẩy tới, không kéo lùi. */
  void cutOff(UserId one, UserId other, Instant at);

  /** Việc xảy ra lúc {@code at} có trước lần chặn gần nhất giữa hai người không. */
  boolean isBeforeCutOff(UserId one, UserId other, Instant at);

  void purge(Instant before);
}
