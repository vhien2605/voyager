package vt.voyager.community_service.application.port.inbound;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.application.dto.ConversationView;

public interface ConversationPort {
  /** Rỗng nghĩa là chưa có và hai người nhắn được. Gọi ngoài giao dịch. */
  Optional<UUID> existingDirect(UUID me, UUID other);

  /** Gọi trong giao dịch, sau {@link #existingDirect}. */
  UUID createDirect(UUID me, UUID other);

  ConversationView view(UUID me, UUID id);
}
