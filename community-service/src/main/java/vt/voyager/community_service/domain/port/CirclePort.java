package vt.voyager.community_service.domain.port;

import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.UserId;

public interface CirclePort {
  /**
   * @throws vt.voyager.community_service.domain.exception.DependencyUnavailableException khi chưa
   *     nhớ gì và không hỏi được
   */
  Circle of(UserId user);

  /** Bỏ Circle đang nhớ của người này. */
  void forget(UserId user);
}
