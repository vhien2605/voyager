package vt.voyager.user_service.domain.port;

import java.time.Instant;
import vt.voyager.user_service.domain.value.UserId;

/** Ném {@code RevocationUnavailableException} khi kho thu hồi không truy cập được. */
public interface TokenRevocationPort {
  boolean isRevoked(String sessionId, UserId userId, Instant issuedAt);

  void revokeSession(String sessionId);

  /** Chặn mọi token của User được cấp trước {@code issuedBefore}. */
  void revokeUser(UserId userId, Instant issuedBefore);
}
