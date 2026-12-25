package vt.voyager.community_service.domain.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.UserId;

public interface ConversationRepository extends Repository<Conversation> {
  Optional<Conversation> find(ConversationId id);

  /** Như {@link #find} nhưng khoá dòng tới hết giao dịch. */
  Optional<Conversation> lock(ConversationId id);

  Optional<ConversationId> findDirect(UserId one, UserId other);

  /** Trả id của cuộc trò chuyện của cặp này, có thể do người kia vừa tạo. */
  ConversationId add(Conversation direct);

  Optional<ConversationId> findGroup(UserId creator, UUID clientRequestId);

  /** Nhóm và các thành viên; {@code false} khi yêu cầu này đã tạo nhóm rồi. */
  boolean add(Conversation group, UserId creator, UUID clientRequestId);

  /** Ghi dòng cuộc trò chuyện và những thành viên đã rời, đã đổi, mới vào. */
  void save(Conversation conversation);

  /** Xoá các dòng thành viên còn lại và cuộc trò chuyện; tin và file phải xoá trước. */
  void remove(ConversationId id);

  /** Chỉ tiến, không lùi; trả {@code true} khi có tiến. */
  boolean markDelivered(ConversationId id, UserId member, long seq);

  /** Như trên cho nhiều cuộc trò chuyện một lượt; trả id những cuộc đã tiến. */
  List<ConversationId> markDelivered(UserId member, Map<ConversationId, Long> seqs);

  /**
   * Đã xem và Đã nhận tiến tới {@code seq}, không quá tin mới nhất, không lùi; trả {@code true} khi
   * Đã xem tiến.
   */
  boolean markRead(ConversationId id, UserId member, long seq);

  /** Trả {@code true} khi giá trị thật sự đổi. */
  boolean mute(ConversationId id, UserId member, boolean muted);

  boolean isMember(ConversationId id, UserId user);
}
