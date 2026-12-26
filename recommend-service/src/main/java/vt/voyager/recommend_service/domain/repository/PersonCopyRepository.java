package vt.voyager.recommend_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;

public interface PersonCopyRepository extends Repository<PersonCopy> {

  /** Ghi hoặc xoá theo trạng thái của từng bản; không ghi được bản nào đó thì ném lỗi. */
  void saveAll(Collection<PersonCopy> copies);

  /** Xoá các bản sao không được ghi lại từ lúc {@code began}. */
  void removeWrittenBefore(Instant began);
}
