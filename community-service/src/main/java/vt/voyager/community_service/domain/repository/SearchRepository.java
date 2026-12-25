package vt.voyager.community_service.domain.repository;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.value.ConversationTitle;
import vt.voyager.community_service.domain.value.SearchCursor;
import vt.voyager.community_service.domain.value.SearchHit;
import vt.voyager.community_service.domain.value.SearchTerm;
import vt.voyager.community_service.domain.value.UserId;

public interface SearchRepository {
  /**
   * Tin TEXT chưa thu hồi trùng từ khoá, của những cuộc người này đang ở trong, mới nhất trước.
   * {@code conversationId} và {@code after} có thể null.
   */
  List<SearchHit> messages(
      UserId user, SearchTerm term, UUID conversationId, SearchCursor after, int limit);

  /** Mọi cuộc trò chuyện có tin của người này, tin cuối mới nhất trước. */
  List<ConversationTitle> titles(UserId user);
}
