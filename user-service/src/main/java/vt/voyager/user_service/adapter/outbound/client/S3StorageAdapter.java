package vt.voyager.user_service.adapter.outbound.client;

import java.net.URI;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import vt.voyager.user_service.adapter.configuration.StorageProperties;
import vt.voyager.user_service.domain.exception.StorageUnavailableException;
import vt.voyager.user_service.domain.port.ObjectStoragePort;

@Component
@RequiredArgsConstructor
public class S3StorageAdapter implements ObjectStoragePort {
  private final S3Client s3;
  private final S3Presigner presigner;
  private final StorageProperties storage;

  @Override
  public URI presignUpload(
      String objectKey, String contentType, long contentLength, Duration validFor) {
    try {
      // Ký link không gọi mạng, nên phải hỏi kho trước để còn trả 503.
      s3.headBucket(b -> b.bucket(storage.uploadBucket()));
      return URI.create(
          presigner
              .presignPutObject(
                  p ->
                      p.signatureDuration(validFor)
                          .putObjectRequest(
                              o ->
                                  o.bucket(storage.uploadBucket())
                                      .key(objectKey)
                                      .contentType(contentType)
                                      .contentLength(contentLength)))
              .url()
              .toString());
    } catch (SdkException e) {
      throw new StorageUnavailableException(e);
    }
  }

  @Override
  public boolean hasUpload(String objectKey) {
    try {
      s3.headObject(b -> b.bucket(storage.uploadBucket()).key(objectKey));
      return true;
    } catch (NoSuchKeyException e) {
      return false;
    } catch (SdkException e) {
      throw new StorageUnavailableException(e);
    }
  }
}
