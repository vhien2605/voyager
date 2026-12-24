package vt.voyager.user_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.user_service.application.dto.AiProfileResult;

public interface AiProfileQueryPort {
  AiProfileResult getProfileForAi(UUID userId);
}
