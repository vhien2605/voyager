package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.value.UserId;

public interface ConversationRepository {
  Optional<Conversation> find(UUID id);

  /** Như {@link #find} nhưng khoá dòng tới hết giao dịch. */
  Optional<Conversation> lock(UUID id);

  Optional<UUID> findDirect(UserId one, UserId other);

  /** Trả id của cuộc trò chuyện của cặp này, có thể do người kia vừa tạo. */
  UUID createDirect(UUID id, UserId one, UserId other, Instant now);

  void recordMessage(UUID id, long seq, Instant sentAt);

  /** Người gửi coi như đã nhận và đã xem tin của mình. */
  void markSent(UUID id, UserId sender, long seq);

  /** Chỉ tiến, không lùi. */
  void markDelivered(UUID id, UserId member, long seq);

  /** Số cuộc trò chuyện của người này có tin sau Đã xem. */
  int unreadCount(UserId user);
}
