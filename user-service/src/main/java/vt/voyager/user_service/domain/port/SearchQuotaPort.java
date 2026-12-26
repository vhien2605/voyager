package vt.voyager.user_service.domain.port;

import java.time.Instant;
import java.util.Optional;
import vt.voyager.user_service.domain.value.UserId;

public interface SearchQuotaPort {
  /** Tính một lượt tìm người. Đã đầy thì không tính và trả giờ tìm tiếp được. */
  Optional<Instant> take(UserId user, Instant now);
}
