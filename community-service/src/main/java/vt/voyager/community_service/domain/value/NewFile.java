package vt.voyager.community_service.domain.value;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** File người gửi khai trước khi tải lên. Hiện chỉ nhận ảnh. */
public record NewFile(String kind, String contentType, Long size) {
  private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
  private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
  /** Link tải ảnh lên sống từng này. */
  public static final Duration UPLOAD_LINK = Duration.ofMinutes(10);

  /** 1 đến 10 ảnh đúng loại, đúng cỡ; sai một file là cả yêu cầu bị từ chối. */
  public static void requireAcceptable(List<NewFile> files) {
    if (files == null
        || files.isEmpty()
        || files.size() > Attachment.MAX_PER_MESSAGE
        || !files.stream().allMatch(it -> it != null && it.acceptable())) {
      throw new InvalidFieldException("files");
    }
  }

  private boolean acceptable() {
    return AttachmentKind.IMAGE.name().equals(kind)
        && contentType != null
        && IMAGE_TYPES.contains(contentType)
        && size != null
        && size >= 1
        && size <= MAX_IMAGE_BYTES;
  }
}
