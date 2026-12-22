package vt.voyager.user_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.application.dto.SessionCheckQuery;
import vt.voyager.user_service.application.port.inbound.SessionPort;

@Component
public class SessionFacade {
  private final SessionPort sessions;

  public SessionFacade(SessionPort sessions) {
    this.sessions = sessions;
  }

  public boolean isRevoked(UUID userId, String sessionId, Instant issuedAt, boolean sensitive) {
    return sessions.isRevoked(new SessionCheckQuery(userId, sessionId, issuedAt, sensitive));
  }

  public void logout(String sessionId) {
    sessions.logout(sessionId);
  }
}
