package vt.voyager.place_service.domain.port;

import java.time.Instant;
import vt.voyager.place_service.domain.value.UserId;

public interface TokenRevocationPort {
  boolean isRevoked(String sessionId, UserId userId, Instant issuedAt);
}
