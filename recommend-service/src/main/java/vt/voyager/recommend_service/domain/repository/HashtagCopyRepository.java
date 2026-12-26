package vt.voyager.recommend_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import vt.voyager.recommend_service.domain.aggregate.HashtagCopy;

public interface HashtagCopyRepository extends Repository<HashtagCopy> {

  void saveAll(Collection<HashtagCopy> copies);

  /** Xoá các thẻ không được ghi lại từ lúc {@code began}. */
  void removeWrittenBefore(Instant began);
}
