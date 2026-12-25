package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/**
 * Một dòng của danh sách, nhìn từ phía một thành viên. {@code peer} chỉ có ở cuộc riêng; chữ của
 * {@code lastMessage} đã được cắt ngắn, file của nó chỉ đếm số ({@code attachments}) và loại của
 * file đầu ({@code attachment}).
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
    int attachments) {

  public boolean unread() {
    return lastMessage.seq() > readSeq;
  }

  public PageCursor cursor() {
    return new PageCursor(lastMessageAt, id);
  }
}
