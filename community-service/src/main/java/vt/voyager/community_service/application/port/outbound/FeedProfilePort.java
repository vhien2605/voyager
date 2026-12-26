package vt.voyager.community_service.application.port.outbound;

import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.domain.value.UserId;

public interface FeedProfilePort {
  /** Không hỏi được trong 1 giây thì trả {@link FeedProfile#OFF}. */
  FeedProfile of(UserId user);
}
