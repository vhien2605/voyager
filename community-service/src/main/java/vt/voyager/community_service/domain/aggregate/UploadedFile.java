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
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Một file người dùng tải lên, đi từ lúc xin link tới lúc media-worker xử lý xong hoặc hỏng; nó nằm ở
 * đâu là việc của lớp con. {@code result} chỉ có khi {@code READY}.
 */
public abstract class UploadedFile implements Aggregate<AttachmentId> {
  /** Xin link rồi phải gửi trong khoảng này. */
  public static final Duration SEND_WITHIN = Duration.ofHours(1);
  /** Quá lâu hơn thế thì dòng chưa gửi bị xoá, file chờ xử lý thành lỗi. */
  public static final Duration GIVE_UP_AFTER = Duration.ofHours(24);

  public static final int MAX_PER_MESSAGE = 10;

  private final AttachmentId id;
  private final UserId owner;
  private final AttachmentKind kind;
  private final String objectKey;
  private final Instant requestedAt;
  private AttachmentStatus status;
  private Instant processingStartedAt;
  private ProcessedFile result;
  private AttachmentError error;

  protected UploadedFile(
      AttachmentId id,
      UserId owner,
      AttachmentKind kind,
      String objectKey,
      AttachmentStatus status,
      Instant requestedAt,
      Instant processingStartedAt,
      ProcessedFile result,
      AttachmentError error) {
    this.id = id;
    this.owner = owner;
    this.kind = kind;
    this.objectKey = objectKey;
    this.status = status;
    this.requestedAt = requestedAt;
    this.processingStartedAt = processingStartedAt;
    this.result = result;
    this.error = error;
  }

  /** Các file muốn gắn một lần: tối đa 10, không trùng. */
  public static void requireSendable(List<UUID> ids) {
    if (ids.size() > MAX_PER_MESSAGE
        || ids.stream().anyMatch(it -> it == null)
        || ids.stream().distinct().count() != ids.size()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }

  /** Của người này, chưa dùng vào đâu và còn trong 1 giờ. */
  protected boolean unusedBy(UserId user, Instant now) {
    return owner.equals(user)
        && status == AttachmentStatus.UPLOADING
        && requestedAt.isAfter(now.minus(SEND_WITHIN));
  }

  /** Lớp con vừa đặt file vào chỗ của nó. */
  protected void startProcessing(Instant now) {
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
    return other != null && other.getClass() == getClass() && id.equals(((UploadedFile) other).id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
