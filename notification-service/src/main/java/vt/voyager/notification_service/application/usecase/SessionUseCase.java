package vt.voyager.notification_service.application.usecase;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.notification_service.application.port.inbound.SessionPort;
import vt.voyager.notification_service.domain.exception.RevocationUnavailableException;
import vt.voyager.notification_service.domain.port.TokenRevocationPort;
import vt.voyager.notification_service.domain.value.UserId;

@RequiredArgsConstructor
public class SessionUseCase implements SessionPort {
  private final TokenRevocationPort revocations;

  @Override
  public boolean isRevoked(UUID userId, String sessionId, Instant issuedAt) {
    try {
      return revocations.isRevoked(sessionId, new UserId(userId), issuedAt);
    } catch (RevocationUnavailableException e) {
      return false;
    }
  }
}
