package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

public interface ReviewModerationPort {
  /** Trong một giao dịch; {@code seenVersion} là bản kiểm duyệt viên đang thấy. */
  void remove(UserId moderator, ReviewId id, long seenVersion);
}
