package vt.voyager.user_service.application.port.inbound;

import vt.voyager.user_service.application.dto.ActivityPageResult;
import vt.voyager.user_service.application.dto.ActivityQuery;

public interface ActivityPort {
  ActivityPageResult myActivities(ActivityQuery query);

  void recordAccountEvents();
}
