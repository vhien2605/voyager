package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.NotMessageSenderException;

/** Tin đã thu hồi có {@code text} rỗng và không còn trích dẫn. */
public record Message(
    long seq,
    UserId senderId,
    UUID clientMessageId,
    MessageKind kind,
    String text,
    Instant sentAt,
    boolean recalled,
    Quote replyTo) {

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
