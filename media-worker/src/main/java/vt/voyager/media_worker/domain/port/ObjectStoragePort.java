package vt.voyager.media_worker.domain.port;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PictureImages;
import vt.voyager.media_worker.domain.value.PublicUrls;

public interface ObjectStoragePort {
  byte[] readUpload(String objectKey);

  PublicUrls publish(UUID assetId, AvatarImages images);

  /** Ghi vào bucket riêng tư của tin nhắn. */
  void publishPicture(UUID assetId, PictureImages images);

  /** Ghi {@code 720.mp4} và {@code poster.jpg} từ đĩa vào bucket riêng tư của tin nhắn. */
  void publishVideo(UUID assetId, Path video, Path poster);

  /** Xoá mọi cỡ của asset, dù là ảnh đại diện hay file của tin nhắn. */
  void remove(UUID assetId);

  void removeUpload(String objectKey);

  /** Tải file gốc về đĩa theo dòng, không giữ trọn trong bộ nhớ. */
  void download(String objectKey, Path file, Duration timeLimit);
}
