package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.value.ConversationSummary;
import vt.voyager.community_service.domain.value.PageCursor;
import vt.voyager.community_service.domain.value.UserId;

public interface ConversationRepository {
  Optional<Conversation> find(UUID id);

  /** Như {@link #find} nhưng khoá dòng tới hết giao dịch. */
  Optional<Conversation> lock(UUID id);

  Optional<UUID> findDirect(UserId one, UserId other);

  /** Trả id của cuộc trò chuyện của cặp này, có thể do người kia vừa tạo. */
  UUID createDirect(UUID id, UserId one, UserId other, Instant now);

  Optional<UUID> findGroup(UserId creator, UUID clientRequestId);

  /** Chỉ tạo dòng cuộc trò chuyện; {@code false} khi yêu cầu này đã tạo nhóm rồi. */
  boolean createGroup(UUID id, String name, UserId creator, UUID clientRequestId, Instant now);

  /** Thêm làm MEMBER, hai con trỏ ở 0, thứ tự vào nhóm là ({@code joinedSeq}, vị trí trong danh sách). */
  void addMembers(UUID id, List<UserId> members, long joinedSeq, Instant now);

  void promote(UUID id, UserId member);

  void removeMember(UUID id, UserId member);

  /** Đổi tên và tăng phiên bản. */
  void rename(UUID id, String name);

  /** Xoá dòng cuộc trò chuyện; thành viên, tin và file phải xoá trước. */
  void delete(UUID id);

  void recordMessage(UUID id, long seq, Instant sentAt);

  /** Người gửi coi như đã nhận và đã xem tin của mình. */
  void markSent(UUID id, UserId sender, long seq);

  /** Chỉ tiến, không lùi; trả {@code true} khi có tiến. */
  boolean markDelivered(UUID id, UserId member, long seq);

  /** Như trên cho nhiều cuộc trò chuyện một lượt; trả id những cuộc đã tiến. */
  List<UUID> markDelivered(UserId member, Map<UUID, Long> seqs);

  /**
   * Đã xem và Đã nhận tiến tới {@code seq}, không quá tin mới nhất, không lùi; trả {@code true} khi
   * Đã xem tiến.
   */
  boolean markRead(UUID id, UserId member, long seq);

  /** Trả {@code true} khi giá trị thật sự đổi. */
  boolean mute(UUID id, UserId member, boolean muted);

  boolean isMember(UUID id, UserId user);

  /** Các cuộc trò chuyện có tin, tin cuối mới nhất trước, tối đa {@code limit}. */
  List<ConversationSummary> summaries(UserId user, PageCursor after, int limit);

  /** Cùng dòng đó cho đúng những cuộc này; cuộc người này không ở trong thì không có. */
  List<ConversationSummary> summaries(UserId user, Collection<UUID> ids);

  /** Số cuộc trò chuyện của người này có tin sau Đã xem, trừ cuộc đã tắt thông báo. */
  int unreadCount(UserId user);
}
