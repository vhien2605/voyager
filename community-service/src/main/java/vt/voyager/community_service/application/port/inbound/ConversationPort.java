package vt.voyager.community_service.application.port.inbound;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.application.dto.ConversationList;
import vt.voyager.community_service.application.dto.ConversationView;
import vt.voyager.community_service.domain.value.PageCursor;

public interface ConversationPort {
  /** Rỗng nghĩa là chưa có và hai người nhắn được. Gọi ngoài giao dịch. */
  Optional<UUID> existingDirect(UUID me, UUID other);

  /** Gọi trong giao dịch, sau {@link #existingDirect}. */
  UUID createDirect(UUID me, UUID other);

  ConversationView view(UUID me, UUID id);

  /** Gọi ngoài giao dịch: có hỏi user-service. */
  ConversationList list(UUID me, PageCursor after, Integer size);

  int unreadCount(UUID me);

  /** Gọi ngoài giao dịch: mỗi câu lệnh tự commit, rồi mới báo Receipt. */
  void markRead(UUID me, UUID id, long seq);

  /** Gọi trong giao dịch. */
  void mute(UUID me, UUID id, boolean muted);
}
