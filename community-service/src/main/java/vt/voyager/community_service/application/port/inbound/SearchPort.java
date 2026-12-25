package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.SearchResult;
import vt.voyager.community_service.domain.value.SearchCursor;

public interface SearchPort {
  /** Chỉ đọc; gọi ngoài giao dịch vì có hỏi user-service. */
  SearchResult search(UUID me, String q, UUID conversationId, SearchCursor after);
}
