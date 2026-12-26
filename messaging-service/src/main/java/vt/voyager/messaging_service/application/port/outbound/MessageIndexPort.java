package vt.voyager.messaging_service.application.port.outbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.SearchTerm;

/** Search index ở recommend-service. Chỉ cho biết tin nào khớp: chữ và quyền đọc lại từ tin gốc. */
public interface MessageIndexPort {
  /**
   * Các tin khớp trong đúng những cuộc này, mới nhất trước; {@code after} có thể null. Không tìm được
   * lúc này thì ném {@code DependencyUnavailableException}.
   */
  List<SearchCursor> find(
      SearchTerm term, List<UUID> conversationIds, SearchCursor after, int limit);
}
