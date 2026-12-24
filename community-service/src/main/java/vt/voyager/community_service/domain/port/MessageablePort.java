package vt.voyager.community_service.domain.port;

import vt.voyager.community_service.domain.value.Messageable;
import vt.voyager.community_service.domain.value.UserId;

public interface MessageablePort {
  /**
   * @throws vt.voyager.community_service.domain.exception.DependencyUnavailableException khi chưa có
   *     câu trả lời nhớ sẵn và không hỏi được
   */
  Messageable between(UserId me, UserId other);

  /** Bỏ câu trả lời đã nhớ của cặp này. */
  void forget(UserId one, UserId other);
}
