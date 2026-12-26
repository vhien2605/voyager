package vt.voyager.messaging_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.messaging_service.domain.exception.NotMessageSenderException;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.SystemLine;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Tin đã thu hồi có {@code text} rỗng, không còn trích dẫn. {@code text} rỗng chưa chắc là đã thu
 * hồi: tin chỉ có ảnh cũng rỗng.
 */
public class Message implements Aggregate<MessageId> {
  private final MessageId id;
  private final UserId sender;
  private final UUID clientMessageId;
  private final MessageKind kind;
  private final Instant sentAt;
  private final SystemLine line;
  private String text;
  private Long replyTo;
  private Instant recalledAt;
  private UUID sharedPostId;

  private Message(
      MessageId id,
      UserId sender,
      UUID clientMessageId,
      MessageKind kind,
      String text,
      Long replyTo,
      Instant sentAt,
      Instant recalledAt,
      SystemLine line,
      UUID sharedPostId) {
    this.id = id;
    this.sender = sender;
    this.clientMessageId = clientMessageId;
    this.kind = kind;
    this.text = text;
    this.replyTo = replyTo;
    this.sentAt = sentAt;
    this.recalledAt = recalledAt;
    this.line = line;
    this.sharedPostId = sharedPostId;
  }

  /** Tin của người dùng; {@code replyTo} là số của tin được trả lời. */
  public static Message text(
      MessageId id, UserId sender, UUID clientMessageId, String text, Long replyTo, Instant at) {
    return text(id, sender, clientMessageId, text, replyTo, null, at);
  }

  /** Tin của người dùng mang một bài: chỉ giữ mã bài gốc, {@code text} được rỗng. */
  public static Message text(
      MessageId id,
      UserId sender,
      UUID clientMessageId,
      String text,
      Long replyTo,
      UUID sharedPostId,
      Instant at) {
    return new Message(
        id,
        sender,
        clientMessageId,
        MessageKind.TEXT,
        text,
        replyTo,
        at,
        null,
        null,
        sharedPostId);
  }

  /** System line: người gửi là người làm, không có chữ. */
  public static Message line(MessageId id, UserId actor, SystemLine line, Instant at) {
    return new Message(
        id, actor, UUID.randomUUID(), MessageKind.SYSTEM, "", null, at, null, line, null);
  }

  /** Cho repository đọc lại từ kho. */
  public static Message reconstitute(
      MessageId id,
      UserId sender,
      UUID clientMessageId,
      MessageKind kind,
      String text,
      Long replyTo,
      Instant sentAt,
      Instant recalledAt,
      SystemLine line,
      UUID sharedPostId) {
    return new Message(
        id,
        sender,
        clientMessageId,
        kind,
        text,
        replyTo,
        sentAt,
        recalledAt,
        line,
        sharedPostId);
  }

  /** Dòng hệ thống không trả lời được. */
  public boolean quotable() {
    return kind != MessageKind.SYSTEM;
  }

  public boolean recalled() {
    return recalledAt != null;
  }

  /**
   * Chỉ người gửi thu hồi được tin của mình; dòng hệ thống thì không ai. Trả {@code false} khi đã
   * thu hồi từ trước.
   */
  public boolean recallBy(UserId user, Instant at) {
    if (kind == MessageKind.SYSTEM || !sender.equals(user)) {
      throw new NotMessageSenderException();
    }
    if (recalled()) {
      return false;
    }
    text = "";
    replyTo = null;
    sharedPostId = null;
    recalledAt = at;
    return true;
  }

  @Override
  public MessageId id() {
    return id;
  }

  public UserId sender() {
    return sender;
  }

  public UUID clientMessageId() {
    return clientMessageId;
  }

  public MessageKind kind() {
    return kind;
  }

  public String text() {
    return text;
  }

  public Long replyTo() {
    return replyTo;
  }

  public Instant sentAt() {
    return sentAt;
  }

  public Instant recalledAt() {
    return recalledAt;
  }

  public SystemLine line() {
    return line;
  }

  public UUID sharedPostId() {
    return sharedPostId;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Message it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
