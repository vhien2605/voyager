package vt.voyager.community_service.application.usecase;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.port.inbound.SessionPort;
import vt.voyager.community_service.domain.exception.RevocationUnavailableException;
import vt.voyager.community_service.domain.port.TokenRevocationPort;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class SessionUseCase implements SessionPort {
  private final TokenRevocationPort revocations;

  @Override
  public boolean isRevoked(UUID userId, String sessionId, Instant issuedAt, boolean strict) {
    try {
      return revocations.isRevoked(sessionId, new UserId(userId), issuedAt);
    } catch (RevocationUnavailableException e) {
      if (strict) {
        throw e;
      }
      return false;
    }
  }
}
