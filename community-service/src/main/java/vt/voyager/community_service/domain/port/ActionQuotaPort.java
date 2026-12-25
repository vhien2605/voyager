package vt.voyager.community_service.domain.port;

import java.time.Instant;
import java.util.Optional;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.UserId;

public interface ActionQuotaPort {
  /** Tính một lần làm. Đã đầy thì không tính và trả giờ làm tiếp được. */
  Optional<Instant> take(ActionLimit limit, UserId user, Instant now);
}
