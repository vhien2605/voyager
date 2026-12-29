package vt.voyager.place_service.application.port.inbound;

import java.time.Instant;
import java.util.UUID;

public interface SessionPort {
  /**
   * Redis ngừng thì cho qua, như các API thường khác; {@code strict} thì ném {@link
   * vt.voyager.place_service.domain.exception.RevocationUnavailableException}.
   */
  boolean isRevoked(UUID userId, String sessionId, Instant issuedAt, boolean strict);
}
