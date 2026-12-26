package vt.voyager.user_service.domain.repository;

import java.util.UUID;
import vt.voyager.user_service.domain.aggregate.SearchHistory;
import vt.voyager.user_service.domain.value.UserId;

public interface SearchHistoryRepository extends Repository<SearchHistory> {
  /**
   * Khoá tới hết giao dịch: mọi thao tác ghi lịch sử của một người đi lần lượt. Trả false khi người
   * này chưa có hồ sơ.
   */
  boolean lock(UserId userId);

  SearchHistory find(UserId userId);

  /** Database khớp đúng danh sách này; từ không còn trong đó bị xoá. */
  void save(SearchHistory history);

  void delete(UserId userId, UUID entryId);

  void deleteAll(UserId userId);
}
