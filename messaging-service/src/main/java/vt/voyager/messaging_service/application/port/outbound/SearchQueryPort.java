package vt.voyager.messaging_service.application.port.outbound;

import java.util.List;
import vt.voyager.messaging_service.application.dto.ConversationTitle;
import vt.voyager.messaging_service.application.dto.SearchHit;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.UserId;

public interface SearchQueryPort {
  /** Trong các tin này, những tin TEXT chưa thu hồi; giữ nguyên thứ tự. */
  List<SearchHit> messages(List<SearchCursor> found);

  /** Mọi cuộc trò chuyện có tin của người này, tin cuối mới nhất trước. */
  List<ConversationTitle> titles(UserId user);
}
