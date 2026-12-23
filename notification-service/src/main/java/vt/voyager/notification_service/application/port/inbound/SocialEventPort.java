package vt.voyager.notification_service.application.port.inbound;

import vt.voyager.notification_service.application.dto.SocialEventCommand;

public interface SocialEventPort {
  void handle(SocialEventCommand event);
}
