package vt.voyager.notification_service.application.port.inbound;

import java.util.List;
import vt.voyager.notification_service.application.dto.SocialEventCommand;
import vt.voyager.notification_service.domain.value.BellChange;

public interface SocialEventPort {
  /** Trả về những chuông vừa đổi; event lặp thì rỗng. */
  List<BellChange> handle(SocialEventCommand event);
}
