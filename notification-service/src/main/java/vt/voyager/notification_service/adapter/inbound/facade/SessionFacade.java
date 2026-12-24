package vt.voyager.notification_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.notification_service.application.port.inbound.SessionPort;

@Component
@RequiredArgsConstructor
public class SessionFacade {
  private final SessionPort sessions;

  public boolean isRevoked(UUID userId, String sessionId, Instant issuedAt) {
    return sessions.isRevoked(userId, sessionId, issuedAt);
  }
}
