package vt.voyager.place_service.domain.port;

import java.util.Set;
import vt.voyager.place_service.domain.value.UserId;

public interface BlockedUsersPort {
  /**
   * Những người đang chặn nhau với {@code viewer}, cả hai chiều. Không hỏi được thì dùng bản đang
   * nhớ, không có nữa thì rỗng: đánh giá vốn công khai (ADR-006).
   */
  Set<UserId> blockedWith(UserId viewer);
}
