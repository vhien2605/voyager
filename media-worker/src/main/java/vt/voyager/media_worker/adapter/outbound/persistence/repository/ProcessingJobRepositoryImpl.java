package vt.voyager.media_worker.adapter.outbound.persistence.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository.SpringDataMediaAssetRepository;
import vt.voyager.media_worker.domain.repository.ProcessingJobRepository;

@Repository
@RequiredArgsConstructor
public class ProcessingJobRepositoryImpl implements ProcessingJobRepository {
  private final SpringDataMediaAssetRepository jpa;

  @Override
  public boolean claim(UUID ownerId, long requestSeq) {
    return jpa.insertJob(ownerId, requestSeq) == 1;
  }

  @Override
  public boolean isClaimed(UUID ownerId, long requestSeq) {
    return jpa.hasJob(ownerId, requestSeq);
  }
}
