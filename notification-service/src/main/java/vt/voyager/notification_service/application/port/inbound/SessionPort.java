package vt.voyager.notification_service.application.port.inbound;

import java.time.Instant;
import java.util.UUID;

public interface SessionPort {
  /** Redis ngừng thì cho qua, như các API thường khác. */
  boolean isRevoked(UUID userId, String sessionId, Instant issuedAt);
}
