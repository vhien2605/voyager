package vt.voyager.place_service.domain.repository;

import java.util.Set;
import vt.voyager.place_service.domain.aggregate.Contributor;
import vt.voyager.place_service.domain.value.UserId;

public interface ContributorRepository {
  /**
   * Tạo dòng nếu chưa có rồi khoá tới hết giao dịch. Mọi giao dịch ghi của đánh giá khoá ở đây
   * trước tiên.
   */
  Contributor lock(UserId id);

  void save(Contributor contributor);

  /** Những người đang được ghi là bị khoá. */
  Set<UserId> lockedIds();
}
