package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.SearchEntryResult;
import vt.voyager.user_service.application.port.inbound.SearchHistoryPort;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.domain.aggregate.SearchHistory;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.repository.SearchHistoryRepository;
import vt.voyager.user_service.domain.value.UserId;

/**
 * Mỗi thao tác ghi khoá dòng User trước: hai máy cùng ghi thì không quá 10 dòng, không trùng
 * (write skew, phantom), và từ vừa xoá không bị lượt ghi đang chạy đưa về (lost update).
 */
@RequiredArgsConstructor
public class SearchHistoryUseCase implements SearchHistoryPort {
  private final SearchHistoryRepository histories;
  private final PublicProfileQueryPort people;
  private final Clock clock;

  @Override
  public List<SearchEntryResult> list(UUID user) {
    return histories.find(new UserId(user)).entries().stream()
        .map(it -> new SearchEntryResult(it.id(), it.text(), it.searchedAt()))
        .toList();
  }

  @Override
  public void record(UUID user, String text) {
    String cleaned = SearchHistory.clean(text);
    var id = new UserId(user);
    if (!histories.lock(id)) {
      throw new ProfileNotFoundException();
    }
    // Cùng phép bỏ dấu với ô tìm người.
    histories.save(histories.find(id).record(cleaned, people.fold(cleaned), clock.instant()));
  }

  @Override
  public void delete(UUID user, UUID entryId) {
    var id = new UserId(user);
    histories.lock(id);
    // Xoá thẳng, không qua aggregate: một câu không đọc trước, không luật nào bị phá khi bớt từ.
    histories.delete(id, entryId);
  }

  @Override
  public void deleteAll(UUID user) {
    var id = new UserId(user);
    histories.lock(id);
    // Xoá thẳng như trên; save() không nhận danh sách rỗng vì "not in ()".
    histories.deleteAll(id);
  }
}
