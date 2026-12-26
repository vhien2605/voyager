package vt.voyager.community_service.application.port.outbound;

import java.util.Optional;
import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.domain.value.UserId;

public interface FeedProfilePort {
  /** Không hỏi được trong 1 giây thì trống: khác với người đã tắt cá nhân hoá. */
  Optional<FeedProfile> of(UserId user);
}
