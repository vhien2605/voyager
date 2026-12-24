package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;

public interface SocialEventPort {
  /** Hai người huỷ kết bạn hoặc một người chặn người kia. */
  void relationshipEnded(UUID one, UUID other);
}
