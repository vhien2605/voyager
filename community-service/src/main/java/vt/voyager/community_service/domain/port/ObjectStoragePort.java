package vt.voyager.community_service.domain.port;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import vt.voyager.community_service.domain.value.Upload;

/** Kho chứa file gốc người dùng tải lên. */
public interface ObjectStoragePort {
  /**
   * Link PUT của từng file, theo thứ tự; chỉ nhận đúng loại và cỡ đã khai.
   *
   * @throws vt.voyager.community_service.domain.exception.DependencyUnavailableException khi kho không trả lời
   */
  List<URI> presignUploads(List<Upload> uploads, Duration validFor);

  /**
   * @throws vt.voyager.community_service.domain.exception.DependencyUnavailableException khi kho không trả lời
   */
  boolean hasUpload(String objectKey);
}
