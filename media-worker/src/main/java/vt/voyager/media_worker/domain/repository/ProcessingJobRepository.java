package vt.voyager.media_worker.domain.repository;

import java.util.UUID;

public interface ProcessingJobRepository {
  /** false nếu yêu cầu này của chủ sở hữu đã được xử lý. */
  boolean claim(UUID ownerId, long requestSeq);

  boolean isClaimed(UUID ownerId, long requestSeq);
}
