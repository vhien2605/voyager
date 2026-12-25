package vt.voyager.media_worker.domain.repository;

import java.util.UUID;
import vt.voyager.media_worker.domain.aggregate.MediaAsset;

public interface MediaAssetRepository extends Repository<MediaAsset> {
  void save(MediaAsset asset);

  /** false nếu attachment này đã có asset. */
  boolean addAttachment(MediaAsset asset);

  boolean exists(UUID assetId);

  boolean existsForAttachment(UUID attachmentId);

  void delete(UUID assetId);
}
