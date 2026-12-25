package vt.voyager.community_service.domain.repository;

import vt.voyager.community_service.domain.aggregate.ContentRemoval;

/** Chỉ ghi thêm. */
public interface ContentRemovalRepository extends Repository<ContentRemoval> {
  void add(ContentRemoval removal);
}
