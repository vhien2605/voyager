package vt.voyager.community_service.domain.port;

import java.time.Instant;
import java.util.Optional;
import vt.voyager.community_service.domain.value.UserId;

public interface SendQuotaPort {
  /** Tính một lần gửi. Đã đầy thì không tính và trả giờ gửi tiếp được. */
  Optional<Instant> take(UserId sender, Instant now);
}
