package vt.voyager.user_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.user_service.application.dto.SearchEntryResult;

public interface SearchHistoryPort {
  /** Mới nhất trước. */
  List<SearchEntryResult> list(UUID user);

  void record(UUID user, String text);

  void delete(UUID user, UUID entryId);

  void deleteAll(UUID user);
}
