package vt.voyager.place_service.adapter.outbound.client;

import java.net.URI;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.place_service.adapter.configuration.StorageProperties;
import vt.voyager.place_service.domain.exception.PhotoUnavailableException;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.value.FetchedImage;

/** Bucket ảnh trên S3 hoặc rustfs; URL công khai là {@code <publicUrl>/<bucket>/<key>}. */
@Component
public class S3PhotoStorage implements PhotoStorage {
  private final S3Client s3;
  private final StorageProperties storage;

  public S3PhotoStorage(S3Client s3, StorageProperties storage) {
    this.s3 = s3;
    this.storage = storage;
  }

  @Override
  public void put(String key, FetchedImage image) {
    try {
      s3.putObject(
          b -> b.bucket(storage.bucket()).key(key).contentType(image.contentType()),
          RequestBody.fromBytes(image.bytes()));
    } catch (SdkException e) {
      throw new PhotoUnavailableException("Không ghi được vào storage: " + e.getMessage(), e);
    }
  }

  @Override
  public void delete(String key) {
    try {
      s3.deleteObject(b -> b.bucket(storage.bucket()).key(key));
    } catch (SdkException e) {
      throw new PhotoUnavailableException("Không xoá được khỏi storage: " + e.getMessage(), e);
    }
  }

  @Override
  public URI publicUrl(String key) {
    return URI.create(storage.publicUrl() + "/" + storage.bucket() + "/" + key);
  }
}
