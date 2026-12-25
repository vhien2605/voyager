package vt.voyager.community_service.domain.aggregate;

import java.time.Duration;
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
public class Attachment implements Aggregate<AttachmentId> {
  public static final int MAX_PER_MESSAGE = 10;
  /** Xin link rồi phải gửi trong khoảng này. */
  public static final Duration SEND_WITHIN = Duration.ofHours(1);
  /** Quá lâu hơn thế thì dòng chưa gửi bị xoá, file chờ xử lý thành lỗi. */
  public static final Duration GIVE_UP_AFTER = Duration.ofHours(24);

  private final AttachmentId id;
  private final ConversationId conversation;
  private final UserId owner;
  private final AttachmentKind kind;
  private final String objectKey;
  private final Instant requestedAt;
  private AttachmentStatus status;
  private MessageId message;
  private Integer position;
  private Instant processingStartedAt;
  private ProcessedFile result;
  private AttachmentError error;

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
    this.id = id;
    this.conversation = conversation;
    this.owner = owner;
    this.kind = kind;
    this.objectKey = objectKey;
    this.status = status;
    this.requestedAt = requestedAt;
    this.message = message;
    this.position = position;
    this.processingStartedAt = processingStartedAt;
    this.result = result;
    this.error = error;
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
    return owner.equals(sender)
        && conversation.equals(where)
        && status == AttachmentStatus.UPLOADING
        && requestedAt.isAfter(now.minus(SEND_WITHIN));
  }

  /** Gắn vào tin ở vị trí {@code position} và chờ xử lý. */
  public void sendIn(MessageId message, UserId sender, int position, Instant now) {
    if (!sendable(message.conversation(), sender, now)) {
      throw new InvalidFieldException("attachmentIds");
    }
    this.message = message;
    this.position = position;
    this.status = AttachmentStatus.PROCESSING;
    this.processingStartedAt = now;
  }

  /** Chỉ file đang chờ xử lý mới đổi; trả {@code false} khi không đổi gì. */
  public boolean ready(ProcessedFile result) {
    if (status != AttachmentStatus.PROCESSING) {
      return false;
    }
    this.status = AttachmentStatus.READY;
    this.result = result;
    return true;
  }

  public boolean fail(AttachmentError error) {
    if (status != AttachmentStatus.PROCESSING) {
      return false;
    }
    this.status = AttachmentStatus.FAILED;
    this.error = error;
    return true;
  }

  /** Chờ xử lý quá {@link #GIVE_UP_AFTER} thì thành lỗi. */
  public boolean giveUp(Instant now) {
    return status == AttachmentStatus.PROCESSING
        && processingStartedAt.isBefore(now.minus(GIVE_UP_AFTER))
        && fail(AttachmentError.PROCESSING_FAILED);
  }

  @Override
  public AttachmentId id() {
    return id;
  }

  public ConversationId conversation() {
    return conversation;
  }

  public UserId owner() {
    return owner;
  }

  public AttachmentKind kind() {
    return kind;
  }

  public String objectKey() {
    return objectKey;
  }

  public AttachmentStatus status() {
    return status;
  }

  public Instant requestedAt() {
    return requestedAt;
  }

  public MessageId message() {
    return message;
  }

  public Integer position() {
    return position;
  }

  public Instant processingStartedAt() {
    return processingStartedAt;
  }

  public ProcessedFile result() {
    return result;
  }

  public AttachmentError error() {
    return error;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Attachment it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
