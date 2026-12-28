package vt.voyager.place_service.domain.port;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import vt.voyager.place_service.domain.value.PhotoUpload;

/** Kho chứa file gốc người dùng tải lên; khác bucket ảnh địa điểm. */
public interface UploadStoragePort {
  /**
   * Link PUT của từng file, theo thứ tự; chỉ nhận đúng loại và cỡ đã khai.
   *
   * @throws vt.voyager.place_service.domain.exception.UploadStorageUnavailableException khi kho
   *     không trả lời
   */
  List<URI> presignUploads(List<PhotoUpload> uploads, Duration validFor);

  /**
   * @throws vt.voyager.place_service.domain.exception.UploadStorageUnavailableException khi kho
   *     không trả lời
   */
  boolean hasUpload(String objectKey);
}
