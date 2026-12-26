package vt.voyager.messaging_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.messaging_service.domain.aggregate.Attachment;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.UserId;

public interface AttachmentRepository extends Repository<Attachment> {
  /** Các file vừa xin trong cùng một yêu cầu. */
  void add(List<Attachment> files);

  /** Trong các id này, những file của người này; không khoá. */
  List<Attachment> find(UserId owner, List<AttachmentId> ids);

  /** Như {@link #find} nhưng khoá các dòng tới hết giao dịch, theo thứ tự id. */
  List<Attachment> lock(UserId owner, List<AttachmentId> ids);

  /** Khoá một file, cho kết quả của media-worker. */
  Optional<Attachment> lock(AttachmentId id);

  /**
   * Khoá tối đa {@code limit} file chờ xử lý từ trước {@code startedBefore}, bỏ qua dòng đang bị
   * giữ.
   */
  List<Attachment> lockStuck(Instant startedBefore, int limit);

  /** Ghi lại các file đang khoá. */
  void save(List<Attachment> files);

  /** Xoá file của một tin; trả asset của những file đã có kết quả. */
  List<UUID> removeOf(MessageId message);

  /** Xoá file của cả cuộc trò chuyện, kể cả file chưa gửi; trả asset của những file đã có. */
  List<UUID> removeAll(ConversationId conversation);

  /** Trả {@code false} khi event này đã xử lý rồi. */
  boolean firstTime(UUID eventId);

  /** Xoá tối đa {@code limit} dòng chưa gửi, xin trước {@code askedBefore}; trả số dòng đã xoá. */
  int removeAbandoned(Instant askedBefore, int limit);
}
