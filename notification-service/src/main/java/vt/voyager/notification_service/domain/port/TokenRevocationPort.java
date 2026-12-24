package vt.voyager.notification_service.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.UserId;

public interface TokenRevocationPort {
  boolean isRevoked(String sessionId, UserId userId, Instant issuedAt);

  /** Tra gộp một lần; trả về những phiên đã bị thu hồi. */
  Set<LoginSession> revoked(Collection<LoginSession> sessions);
}
