package vt.voyager.place_service.domain.port;

import java.util.Set;
import vt.voyager.place_service.domain.value.UserId;

public interface LockedUsersPort {
  /**
   * Mọi tài khoản đang bị khoá, hỏi ngay lúc gọi; rỗng là câu trả lời thật.
   *
   * @throws vt.voyager.place_service.domain.exception.AccountDirectoryUnavailableException khi không hỏi được
   */
  Set<UserId> locked();
}
