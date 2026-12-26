package vt.voyager.recommend_service.domain.repository;

import java.util.Optional;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;

public interface SyncMarkRepository extends Repository<SyncMark> {

  Optional<SyncMark> find(String source);

  void save(SyncMark mark);
}
