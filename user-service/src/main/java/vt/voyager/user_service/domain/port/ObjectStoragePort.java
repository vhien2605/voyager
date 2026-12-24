package vt.voyager.user_service.domain.port;

import java.net.URI;
import java.time.Duration;

public interface ObjectStoragePort {
  /** Link PUT vào bucket riêng tư, buộc đúng kiểu và độ dài. */
  URI presignUpload(String objectKey, String contentType, long contentLength, Duration validFor);

  boolean hasUpload(String objectKey);
}
