package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.FilePlace;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

/** File của một bài viết hoặc một bình luận; chưa đăng thì chưa có chỗ. */
public class PostAttachment extends UploadedFile {
  private FilePlace place;
  private Integer position;

  private PostAttachment(
      AttachmentId id,
      UserId owner,
      AttachmentKind kind,
      String objectKey,
      AttachmentStatus status,
      Instant requestedAt,
      FilePlace place,
      Integer position,
      Instant processingStartedAt,
      ProcessedFile result,
      AttachmentError error) {
    super(
        id, owner, kind, objectKey, status, requestedAt, processingStartedAt, result, error);
    this.place = place;
    this.position = position;
  }

  /** Khoá trong kho của một file mới; link tải lên được ký trước khi có dòng nào. */
  public static String objectKeyOf(AttachmentId id) {
    return "post/" + id.value();
  }

  /** File vừa xin link, chờ tải lên. */
  public static PostAttachment request(
      AttachmentId id, UserId owner, AttachmentKind kind, Instant now) {
    return new PostAttachment(
        id,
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
  public static PostAttachment reconstitute(
      AttachmentId id,
      UserId owner,
      AttachmentKind kind,
      String objectKey,
      AttachmentStatus status,
      Instant requestedAt,
      FilePlace place,
      Integer position,
      Instant processingStartedAt,
      ProcessedFile result,
      AttachmentError error) {
    return new PostAttachment(
        id,
        owner,
        kind,
        objectKey,
        status,
        requestedAt,
        place,
        position,
        processingStartedAt,
        result,
        error);
  }

  /** Của người đăng, chưa dùng và còn trong 1 giờ. */
  public boolean sendable(UserId sender, Instant now) {
    return unusedBy(sender, now);
  }

  /** Gắn vào bài hoặc bình luận ở vị trí {@code position} và chờ xử lý. */
  public void attach(FilePlace place, UserId sender, int position, Instant now) {
    if (!sendable(sender, now)) {
      throw new InvalidFieldException("attachmentIds");
    }
    this.place = place;
    this.position = position;
    startProcessing(now);
  }

  /** Đổi thứ tự hiện khi sửa bài. */
  public void moveTo(int position) {
    if (place == null) {
      throw new IllegalStateException("file chưa gắn vào đâu");
    }
    this.position = position;
  }

  public FilePlace place() {
    return place;
  }

  public Integer position() {
    return position;
  }
}
