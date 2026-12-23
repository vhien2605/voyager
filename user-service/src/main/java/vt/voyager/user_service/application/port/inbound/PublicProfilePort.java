package vt.voyager.user_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.user_service.application.dto.PublicProfileResult;

public interface PublicProfilePort {
  PublicProfileResult view(UUID viewer, UUID target);

  PublicProfileResult viewByUsername(UUID viewer, String username);
}
