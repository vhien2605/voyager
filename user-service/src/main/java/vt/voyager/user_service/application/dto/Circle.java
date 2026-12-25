package vt.voyager.user_service.application.dto;

import java.util.List;
import vt.voyager.user_service.domain.value.UserId;

/**
 * Quan hệ của một người, để service khác quyết ai xem được gì. Bạn bè và người đang theo dõi không
 * gồm tài khoản bị khoá; {@code blocked} là đủ mọi người chặn nhau với người này, cả hai chiều.
 */
public record Circle(List<UserId> friends, List<UserId> following, List<UserId> blocked) {
  /** M16 không giới hạn số người theo dõi nên chỉ trả những người theo dõi gần nhất. */
  public static final int MAX_FOLLOWING = 5_000;
}
