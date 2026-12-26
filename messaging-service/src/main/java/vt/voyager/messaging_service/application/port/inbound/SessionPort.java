package vt.voyager.messaging_service.application.port.inbound;

import java.time.Instant;
import java.util.UUID;

public interface SessionPort {
  /** Redis ngừng thì cho qua. */
  boolean isRevoked(UUID userId, String sessionId, Instant issuedAt);
}
