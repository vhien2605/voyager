package vt.voyager.user_service.application.port.inbound;

import vt.voyager.user_service.application.dto.SessionCheckQuery;

public interface SessionPort {
  boolean isRevoked(SessionCheckQuery query);

  void logout(String sessionId);
}
