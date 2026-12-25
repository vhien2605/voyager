package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.NotMessageSenderException;

/**
 * Tin đã thu hồi có {@code text} rỗng, không còn trích dẫn và file. {@code text} rỗng chưa chắc là
 * đã thu hồi: tin chỉ có ảnh cũng rỗng.
 */
public record Message(
    long seq,
    UserId senderId,
    UUID clientMessageId,
    MessageKind kind,
    String text,
    Instant sentAt,
    boolean recalled,
    Quote replyTo,
    List<Attachment> attachments,
    SystemLine system,
    UUID sharedPostId) {

  /** Tin không mang bài. */
  public Message(
      long seq,
      UserId senderId,
      UUID clientMessageId,
      MessageKind kind,
      String text,
      Instant sentAt,
      boolean recalled,
      Quote replyTo,
      List<Attachment> attachments,
      SystemLine system) {
    this(
        seq,
        senderId,
        clientMessageId,
        kind,
        text,
        sentAt,
        recalled,
        replyTo,
        attachments,
        system,
        null);
  }

  /** Tin của người dùng: không có nội dung hệ thống. */
  public Message(
      long seq,
      UserId senderId,
      UUID clientMessageId,
      MessageKind kind,
      String text,
      Instant sentAt,
      boolean recalled,
      Quote replyTo,
      List<Attachment> attachments) {
    this(
        seq, senderId, clientMessageId, kind, text, sentAt, recalled, replyTo, attachments, null,
        null);
  }

  /** Dòng hệ thống không trả lời được. */
  public boolean quotable() {
    return kind != MessageKind.SYSTEM;
  }

  /** Chỉ người gửi thu hồi được tin của mình; dòng hệ thống thì không ai. */
  public void requireRecallableBy(UserId user) {
    if (kind == MessageKind.SYSTEM || !senderId.equals(user)) {
      throw new NotMessageSenderException();
    }
  }
}
