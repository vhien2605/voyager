package vt.voyager.media_worker.domain.port;

import java.util.UUID;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PublicUrls;

public interface ObjectStoragePort {
  byte[] readUpload(String objectKey);

  PublicUrls publish(UUID assetId, AvatarImages images);

  void remove(UUID assetId);
}
