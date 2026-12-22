package vt.voyager.media_worker.domain.repository;

import java.util.UUID;
import vt.voyager.media_worker.domain.aggregate.MediaAsset;

public interface MediaAssetRepository {
  void save(MediaAsset asset);

  void delete(UUID assetId);
}
