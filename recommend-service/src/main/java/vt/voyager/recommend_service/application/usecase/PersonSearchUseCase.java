package vt.voyager.recommend_service.application.usecase;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.recommend_service.application.dto.PeopleQuery;
import vt.voyager.recommend_service.application.port.inbound.PersonSearchPort;
import vt.voyager.recommend_service.application.port.outbound.PersonMatchPort;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.exception.SearchUnavailableException;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;

@RequiredArgsConstructor
public class PersonSearchUseCase implements PersonSearchPort {
  private final PersonMatchPort matches;
  private final SyncMarkRepository marks;

  @Override
  public List<UUID> search(PeopleQuery query) {
    var found = matches.match(query);
    // Xét mốc sau khi tìm: mốc trống được lưu trước khi chỉ mục được tạo lại.
    if (marks.find(PersonSyncUseCase.SOURCE).filter(SyncMark::isReady).isEmpty()) {
      throw new SearchUnavailableException();
    }
    return found;
  }
}
