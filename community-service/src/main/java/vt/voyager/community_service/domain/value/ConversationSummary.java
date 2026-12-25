package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Một dòng của danh sách, nhìn từ phía một thành viên. {@code peer} chỉ có ở cuộc riêng; chữ của
 * {@code lastMessage} đã được cắt ngắn, file của nó chỉ đếm số ({@code attachments}) và loại của
 * file đầu ({@code attachment}). {@code faces} là những người để vẽ ảnh một Group: vào sớm nhất,
 * không kể người xem; rỗng ở cuộc riêng.
 */
public record ConversationSummary(
    UUID id,
    ConversationKind kind,
    String name,
    UserId peer,
    Message lastMessage,
    Instant lastMessageAt,
    long deliveredSeq,
    long readSeq,
    boolean muted,
    AttachmentKind attachment,
    int attachments,
    List<UserId> faces) {
  /** Số người nhiều nhất trong {@code faces}. */
  public static final int FACES = 2;

  public boolean unread() {
    return lastMessage.seq() > readSeq;
  }

  public PageCursor cursor() {
    return new PageCursor(lastMessageAt, id);
  }
}
