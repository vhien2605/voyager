package vt.voyager.notification_service.application.port.inbound;

import java.util.List;
import vt.voyager.notification_service.application.dto.PostEventCommand;
import vt.voyager.notification_service.domain.value.BellChange;

public interface PostEventPort {
  /** Trả về những chuông vừa đổi; event lặp hoặc cũ thì rỗng. */
  List<BellChange> handle(PostEventCommand event);
}
