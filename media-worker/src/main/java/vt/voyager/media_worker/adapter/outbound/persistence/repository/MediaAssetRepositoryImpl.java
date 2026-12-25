package vt.voyager.media_worker.adapter.outbound.persistence.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity.JpaMediaAsset;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository.SpringDataMediaAssetRepository;
import vt.voyager.media_worker.domain.aggregate.MediaAsset;
import vt.voyager.media_worker.domain.repository.MediaAssetRepository;

@Repository
@RequiredArgsConstructor
public class MediaAssetRepositoryImpl implements MediaAssetRepository {
  private final SpringDataMediaAssetRepository jpa;

  @Override
  public void save(MediaAsset asset) {
    jpa.save(
        new JpaMediaAsset(
            asset.assetId(),
            asset.ownerId(),
            asset.kind().name(),
            asset.requestSeq(),
            asset.attachmentId(),
            asset.createdAt()));
  }

  @Override
  public boolean addAttachment(MediaAsset asset) {
    return jpa.insertAttachment(
            asset.assetId(),
            asset.ownerId(),
            asset.kind().name(),
            asset.attachmentId(),
            asset.createdAt())
        == 1;
  }

  @Override
  public boolean existsForAttachment(UUID attachmentId) {
    return jpa.existsByAttachmentId(attachmentId);
  }

  @Override
  public boolean exists(UUID assetId) {
    return jpa.existsById(assetId);
  }

  @Override
  public void delete(UUID assetId) {
    jpa.deleteById(assetId);
  }
}
