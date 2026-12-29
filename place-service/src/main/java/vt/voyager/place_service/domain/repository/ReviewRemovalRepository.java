package vt.voyager.place_service.domain.repository;

import vt.voyager.place_service.domain.aggregate.ReviewRemoval;

public interface ReviewRemovalRepository {
  void add(ReviewRemoval removal);
}
