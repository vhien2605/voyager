package vt.voyager.community_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.application.port.inbound.SessionPort;

@Component
@RequiredArgsConstructor
public class SessionFacade {
  private final SessionPort sessions;

  public boolean isRevoked(UUID userId, String sessionId, Instant issuedAt, boolean strict) {
    return sessions.isRevoked(userId, sessionId, issuedAt, strict);
  }
}
