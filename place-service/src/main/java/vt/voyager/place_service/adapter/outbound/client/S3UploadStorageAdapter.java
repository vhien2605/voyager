package vt.voyager.place_service.adapter.outbound.client;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.awscore.AwsRequestOverrideConfiguration;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import vt.voyager.place_service.adapter.configuration.ReviewUploadProperties;
import vt.voyager.place_service.domain.exception.UploadStorageUnavailableException;
import vt.voyager.place_service.domain.port.UploadStoragePort;
import vt.voyager.place_service.domain.value.PhotoUpload;

/** Kho hỏng thì từ chối: không đăng ảnh chưa chắc đã có file. */
@Component
@RequiredArgsConstructor
public class S3UploadStorageAdapter implements UploadStoragePort {
  /** Người dùng đang chờ, nên ngắn hơn hạn chung của job ảnh địa điểm. */
  private static final AwsRequestOverrideConfiguration QUICK =
      AwsRequestOverrideConfiguration.builder().apiCallTimeout(Duration.ofSeconds(3)).build();

  private final S3Client s3;
  private final S3Presigner presigner;
  private final ReviewUploadProperties uploads;

  @Override
  public List<URI> presignUploads(List<PhotoUpload> files, Duration validFor) {
    try {
      // Ký link không gọi mạng, nên phải hỏi kho trước để còn trả 503.
      s3.headBucket(b -> b.bucket(uploads.bucket()).overrideConfiguration(QUICK));
      return files.stream().map(it -> presign(it, validFor)).toList();
    } catch (SdkException e) {
      throw new UploadStorageUnavailableException(e);
    }
  }

  private URI presign(PhotoUpload file, Duration validFor) {
    return URI.create(
        presigner
            .presignPutObject(
                p ->
                    p.signatureDuration(validFor)
                        .putObjectRequest(
                            o ->
                                o.bucket(uploads.bucket())
                                    .key(file.objectKey())
                                    .contentType(file.contentType())
                                    .contentLength(file.size())))
            .url()
            .toString());
  }

  @Override
  public boolean hasUpload(String objectKey) {
    try {
      s3.headObject(
          b -> b.bucket(uploads.bucket()).key(objectKey).overrideConfiguration(QUICK));
      return true;
    } catch (NoSuchKeyException e) {
      return false;
    } catch (SdkException e) {
      throw new UploadStorageUnavailableException(e);
    }
  }
}
