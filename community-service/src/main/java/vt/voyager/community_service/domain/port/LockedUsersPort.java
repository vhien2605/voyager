package vt.voyager.community_service.domain.port;

import java.util.Set;
import vt.voyager.community_service.domain.value.UserId;

public interface LockedUsersPort {
  /**
   * Các tài khoản đang bị khoá, có thể chậm tối đa 60 giây.
   *
   * @throws vt.voyager.community_service.domain.exception.DependencyUnavailableException khi chưa
   *     nhớ gì và không hỏi được
   */
  Set<UserId> locked();
}
