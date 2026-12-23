package vt.voyager.media_worker.adapter.outbound.client;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.media_worker.adapter.configuration.StorageProperties;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PublicUrls;

@Component
@RequiredArgsConstructor
public class S3StorageAdapter implements ObjectStoragePort {
  private final S3Client s3;
  private final StorageProperties storage;

  @Override
  public byte[] readUpload(String objectKey) {
    return s3.getObjectAsBytes(b -> b.bucket(storage.uploadBucket()).key(objectKey)).asByteArray();
  }

  @Override
  public PublicUrls publish(UUID assetId, AvatarImages images) {
    return new PublicUrls(
        put(key(assetId, 512), images.large()), put(key(assetId, 128), images.small()));
  }

  @Override
  public void remove(UUID assetId) {
    for (int size : new int[] {512, 128}) {
      s3.deleteObject(b -> b.bucket(storage.mediaBucket()).key(key(assetId, size)));
    }
  }

  private String put(String key, byte[] jpeg) {
    s3.putObject(
        b ->
            b.bucket(storage.mediaBucket())
                .key(key)
                .contentType("image/jpeg")
                .cacheControl("public, max-age=31536000, immutable"),
        RequestBody.fromBytes(jpeg));
    return storage.publicUrl() + "/" + storage.mediaBucket() + "/" + key;
  }

  private static String key(UUID assetId, int size) {
    return assetId + "/" + size + ".jpg";
  }
}
