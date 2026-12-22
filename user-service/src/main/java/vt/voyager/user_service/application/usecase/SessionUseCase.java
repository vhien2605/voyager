package vt.voyager.user_service.application.usecase;

import java.lang.System.Logger.Level;
import vt.voyager.user_service.application.dto.SessionCheckQuery;
import vt.voyager.user_service.application.port.inbound.SessionPort;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.value.UserId;

public class SessionUseCase implements SessionPort {
  private static final System.Logger LOG = System.getLogger(SessionUseCase.class.getName());

  private final TokenRevocationPort revocations;

  public SessionUseCase(TokenRevocationPort revocations) {
    this.revocations = revocations;
  }

  @Override
  public boolean isRevoked(SessionCheckQuery query) {
    try {
      return revocations.isRevoked(
          query.sessionId(), new UserId(query.userId()), query.issuedAt());
    } catch (RevocationUnavailableException e) {
      if (query.sensitive()) {
        throw e;
      }
      // Lùi về giới hạn sống 5 phút của access token (ADR-009).
      LOG.log(Level.WARNING, "Không kiểm tra được thu hồi phiên, cho qua request thường");
      return false;
    }
  }

  @Override
  public void logout(String sessionId) {
    revocations.revokeSession(sessionId);
  }
}
