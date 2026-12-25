package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

/** Chỗ của một file trong một tin; {@code result} chỉ có khi {@code READY}. */
public class Attachment extends UploadedFile {
  public static final int MAX_PER_MESSAGE = 10;

  private final ConversationId conversation;
  private MessageId message;
  private Integer position;

  private Attachment(
      AttachmentId id,
      ConversationId conversation,
      UserId owner,
      AttachmentKind kind,
      String objectKey,
      AttachmentStatus status,
      Instant requestedAt,
      MessageId message,
      Integer position,
      Instant processingStartedAt,
      ProcessedFile result,
      AttachmentError error) {
    super(
        id, owner, kind, objectKey, status, requestedAt, processingStartedAt, result, error);
    this.conversation = conversation;
    this.message = message;
    this.position = position;
  }

  /** Khoá trong kho của một file mới; link tải lên được ký trước khi có dòng nào. */
  public static String objectKeyOf(AttachmentId id) {
    return "chat/" + id.value();
  }

  /** File vừa xin link, chờ tải lên. */
  public static Attachment request(
      AttachmentId id, ConversationId where, UserId owner, AttachmentKind kind, Instant now) {
    return new Attachment(
        id,
        where,
        owner,
        kind,
        objectKeyOf(id),
        AttachmentStatus.UPLOADING,
        now,
        null,
        null,
        null,
        null,
        null);
  }

  /** Cho repository đọc lại từ kho. */
  public static Attachment reconstitute(
      AttachmentId id,
      ConversationId conversation,
      UserId owner,
      AttachmentKind kind,
      String objectKey,
      AttachmentStatus status,
      Instant requestedAt,
      MessageId message,
      Integer position,
      Instant processingStartedAt,
      ProcessedFile result,
      AttachmentError error) {
    return new Attachment(
        id,
        conversation,
        owner,
        kind,
        objectKey,
        status,
        requestedAt,
        message,
        position,
        processingStartedAt,
        result,
        error);
  }

  /** File của một tin muốn gửi: tối đa 10, không trùng. */
  public static void requireSendable(List<UUID> ids) {
    if (ids.size() > MAX_PER_MESSAGE
        || ids.stream().anyMatch(it -> it == null)
        || ids.stream().distinct().count() != ids.size()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }

  /** Của người gửi, đúng cuộc trò chuyện, chưa gửi và còn trong 1 giờ. */
  public boolean sendable(ConversationId where, UserId sender, Instant now) {
    return conversation.equals(where) && unusedBy(sender, now);
  }

  /** Gắn vào tin ở vị trí {@code position} và chờ xử lý. */
  public void sendIn(MessageId message, UserId sender, int position, Instant now) {
    if (!sendable(message.conversation(), sender, now)) {
      throw new InvalidFieldException("attachmentIds");
    }
    this.message = message;
    this.position = position;
    startProcessing(now);
  }

  public ConversationId conversation() {
    return conversation;
  }

  public MessageId message() {
    return message;
  }

  public Integer position() {
    return position;
  }
}
