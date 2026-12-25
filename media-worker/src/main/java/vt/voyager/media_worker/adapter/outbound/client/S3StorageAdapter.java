package vt.voyager.media_worker.adapter.outbound.client;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.media_worker.adapter.configuration.StorageProperties;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PictureImages;
import vt.voyager.media_worker.domain.value.PublicUrls;

@Component
@RequiredArgsConstructor
public class S3StorageAdapter implements ObjectStoragePort {
  private static final String PRIVATE_CACHE = "private, max-age=600, immutable";

  private static final String VIDEO_FILE = "720.mp4";
  private static final String POSTER_FILE = "poster.jpg";
  private static final Duration VIDEO_UPLOAD_LIMIT = Duration.ofMinutes(2);

  /** Các cỡ ảnh nằm một chỗ cho cả lúc ghi lẫn lúc xoá, để thêm cỡ không bỏ sót file. */
  @RequiredArgsConstructor
  private enum AvatarFile {
    LARGE(512, AvatarImages::large),
    SMALL(128, AvatarImages::small);

    private final int size;
    private final Function<AvatarImages, byte[]> jpeg;
  }

  @RequiredArgsConstructor
  private enum PictureFile {
    LARGE(PictureImages.LARGE_EDGE, PictureImages::large),
    MEDIUM(PictureImages.MEDIUM_EDGE, PictureImages::medium),
    SMALL(PictureImages.SMALL_EDGE, PictureImages::small);

    private final int size;
    private final Function<PictureImages, byte[]> jpeg;
  }

  private final S3Client s3;
  private final StorageProperties storage;

  @Override
  public byte[] readUpload(String objectKey) {
    return s3.getObjectAsBytes(b -> b.bucket(storage.uploadBucket()).key(objectKey)).asByteArray();
  }

  @Override
  public PublicUrls publish(UUID assetId, AvatarImages images) {
    return new PublicUrls(
        putAvatar(assetId, AvatarFile.LARGE, images), putAvatar(assetId, AvatarFile.SMALL, images));
  }

  @Override
  public void publishPicture(UUID assetId, PictureImages images) {
    for (PictureFile file : PictureFile.values()) {
      put(
          StorageProperties.CHAT_BUCKET,
          key(assetId, file.size),
          file.jpeg.apply(images),
          PRIVATE_CACHE);
    }
  }

  /** Không cần biết loại asset: xoá khoá không tồn tại là vô hại. */
  @Override
  public void remove(UUID assetId) {
    for (AvatarFile file : AvatarFile.values()) {
      delete(storage.mediaBucket(), key(assetId, file.size));
    }
    for (PictureFile file : PictureFile.values()) {
      delete(StorageProperties.CHAT_BUCKET, key(assetId, file.size));
    }
    delete(StorageProperties.CHAT_BUCKET, assetId + "/" + VIDEO_FILE);
    delete(StorageProperties.CHAT_BUCKET, assetId + "/" + POSTER_FILE);
  }

  @Override
  public void removeUpload(String objectKey) {
    delete(storage.uploadBucket(), objectKey);
  }

  @Override
  public void download(String objectKey, Path file, Duration timeLimit) {
    s3.getObject(
        b ->
            b.bucket(storage.uploadBucket())
                .key(objectKey)
                .overrideConfiguration(o -> o.apiCallTimeout(timeLimit)),
        ResponseTransformer.toFile(file));
  }

  @Override
  public void publishVideo(UUID assetId, Path video, Path poster) {
    putFile(assetId + "/" + VIDEO_FILE, video, "video/mp4");
    putFile(assetId + "/" + POSTER_FILE, poster, "image/jpeg");
  }

  private void putFile(String key, Path file, String contentType) {
    s3.putObject(
        b ->
            b.bucket(StorageProperties.CHAT_BUCKET)
                .key(key)
                .contentType(contentType)
                .cacheControl(PRIVATE_CACHE)
                // Giới hạn chung 15 giây quá ngắn cho file trăm MiB.
                .overrideConfiguration(o -> o.apiCallTimeout(VIDEO_UPLOAD_LIMIT)),
        RequestBody.fromFile(file));
  }

  private void delete(String bucket, String key) {
    s3.deleteObject(b -> b.bucket(bucket).key(key));
  }

  private String putAvatar(UUID assetId, AvatarFile file, AvatarImages images) {
    String key = key(assetId, file.size);
    put(
        storage.mediaBucket(),
        key,
        file.jpeg.apply(images),
        "public, max-age=31536000, immutable");
    return storage.publicUrl() + "/" + storage.mediaBucket() + "/" + key;
  }

  private void put(String bucket, String key, byte[] jpeg, String cacheControl) {
    s3.putObject(
        b -> b.bucket(bucket).key(key).contentType("image/jpeg").cacheControl(cacheControl),
        RequestBody.fromBytes(jpeg));
  }

  private static String key(UUID assetId, int size) {
    return assetId + "/" + size + ".jpg";
  }
}
