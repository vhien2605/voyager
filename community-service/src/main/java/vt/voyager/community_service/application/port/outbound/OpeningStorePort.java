package vt.voyager.community_service.application.port.outbound;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.application.dto.Opening;
import vt.voyager.community_service.domain.value.UserId;

/** Nơi giữ Opening: 30 phút kể từ lần đọc cuối, nhiều nhất 5 cái mỗi người. */
public interface OpeningStorePort {
  /** {@code false} khi đang không giữ được gì, để khỏi gom tín hiệu vô ích. */
  boolean available(UserId user);

  /** Mã của Opening; trống khi không giữ được. Opening thứ sáu đẩy cái cũ nhất ra. */
  Optional<UUID> save(UserId user, Opening opening);

  /** Trống khi không còn hoặc không phải của người này. */
  Optional<Opening> read(UserId user, UUID opening);
}
