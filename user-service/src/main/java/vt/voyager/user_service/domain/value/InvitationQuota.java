package vt.voyager.user_service.domain.value;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import vt.voyager.user_service.domain.exception.FriendRequestLimitException;

/** Tối đa 30 lời mời mới trong 24 giờ trượt. */
public final class InvitationQuota {
  public static final int LIMIT = 30;
  public static final Duration WINDOW = Duration.ofHours(24);

  /** Hạn mức chỉ đếm trong WINDOW, giữ log gấp đôi cho chắc. */
  public static final Duration KEEP_LOG = WINDOW.multipliedBy(2);

  private InvitationQuota() {}

  /** {@code sent}: thời điểm các lời mời trong 24 giờ qua, mới nhất trước. */
  public static void requireRoom(List<Instant> sent) {
    if (sent.size() >= LIMIT) {
      throw new FriendRequestLimitException(sent.get(LIMIT - 1).plus(WINDOW));
    }
  }
}
