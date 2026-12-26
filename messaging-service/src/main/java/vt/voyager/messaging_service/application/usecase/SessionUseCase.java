package vt.voyager.messaging_service.application.usecase;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.messaging_service.application.port.inbound.SessionPort;
import vt.voyager.messaging_service.domain.exception.RevocationUnavailableException;
import vt.voyager.messaging_service.domain.port.TokenRevocationPort;
import vt.voyager.messaging_service.domain.value.UserId;

@RequiredArgsConstructor
public class SessionUseCase implements SessionPort {
  private final TokenRevocationPort revocations;

  @Override
  public boolean isRevoked(UUID userId, String sessionId, Instant issuedAt) {
    try {
      return revocations.isRevoked(sessionId, new UserId(userId), issuedAt);
    } catch (RevocationUnavailableException e) {
      // Không hỏi được danh sách thu hồi thì cho qua.
      return false;
    }
  }
}
