package vt.voyager.community_service.domain.value;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Một file của tin. {@code assetId}, kích thước chỉ có khi {@code READY}. */
public record Attachment(
    UUID id,
    AttachmentKind kind,
    AttachmentStatus status,
    UUID assetId,
    Integer width,
    Integer height,
    Integer durationMs,
    AttachmentError error) {
  public static final int MAX_PER_MESSAGE = 10;
  /** Xin link rồi phải gửi trong khoảng này. */
  public static final Duration SEND_WITHIN = Duration.ofHours(1);
  /** Quá lâu hơn thế thì dòng chưa gửi bị xoá, file chờ xử lý thành lỗi. */
  public static final Duration GIVE_UP_AFTER = Duration.ofHours(24);

  /** File của một tin muốn gửi: tối đa 10, không trùng. */
  public static void requireSendable(List<UUID> ids) {
    if (ids.size() > MAX_PER_MESSAGE
        || ids.stream().anyMatch(it -> it == null)
        || ids.stream().distinct().count() != ids.size()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }
}
