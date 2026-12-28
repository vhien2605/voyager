package vt.voyager.place_service.domain.value;

import java.util.Set;
import vt.voyager.place_service.domain.exception.InvalidReviewException;

/** Ảnh người viết khai trước khi tải lên (D22). */
public record PhotoFile(String contentType, Long size) {
  private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp");
  private static final long MAX_BYTES = 10 * 1024 * 1024;

  public PhotoFile {
    if (contentType == null
        || !TYPES.contains(contentType)
        || size == null
        || size < 1
        || size > MAX_BYTES) {
      throw new InvalidReviewException("files", "Chỉ nhận ảnh JPEG, PNG, WebP tới 10 MB");
    }
  }
}
