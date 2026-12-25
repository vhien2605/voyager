package vt.voyager.user_service.application.port.outbound;

import java.util.List;
import vt.voyager.user_service.application.dto.ActivityPage;
import vt.voyager.user_service.domain.value.Activity;
import vt.voyager.user_service.domain.value.UserId;

public interface ActivityQueryPort {
  /** Mới nhất trước. */
  List<Activity> latest(UserId userId, int limit);

  /** Trang {@code page} tính từ 0, mới nhất trước. */
  ActivityPage page(UserId userId, int page, int size);
}
