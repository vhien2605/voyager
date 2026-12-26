package vt.voyager.recommend_service.application.usecase;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.MessageHit;
import vt.voyager.recommend_service.application.port.inbound.MessageSearchPort;
import vt.voyager.recommend_service.application.port.outbound.MessageMatchPort;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.exception.SearchUnavailableException;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;
import vt.voyager.recommend_service.domain.value.SearchTerm;

public class MessageSearchUseCase implements MessageSearchPort {
  private final MessageMatchPort matches;
  private final SyncMarkRepository marks;

  public MessageSearchUseCase(MessageMatchPort matches, SyncMarkRepository marks) {
    this.matches = matches;
    this.marks = marks;
  }

  @Override
  public List<MessageHit> search(
      String query, List<UUID> conversations, MessageHit after, int size) {
    var term = SearchTerm.of(query);
    var found =
        conversations.isEmpty()
            ? List.<MessageHit>of()
            : matches.match(term, conversations, after, size);
    // Xét mốc sau khi tìm: lượt dựng lại lưu mốc trống trước khi bỏ chỉ mục, nên mốc còn đó nghĩa là
    // đã tìm trên chỉ mục đủ.
    if (marks.find(MessageSyncUseCase.SOURCE).filter(SyncMark::isReady).isEmpty()) {
      throw new SearchUnavailableException();
    }
    return found;
  }
}
