package vt.voyager.recommend_service.application.usecase;

import java.util.List;
import vt.voyager.recommend_service.application.dto.PostHit;
import vt.voyager.recommend_service.application.dto.PostQuery;
import vt.voyager.recommend_service.application.port.inbound.PostSearchPort;
import vt.voyager.recommend_service.application.port.outbound.PostMatchPort;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.exception.SearchUnavailableException;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;

public class PostSearchUseCase implements PostSearchPort {
  private final PostMatchPort matches;
  private final SyncMarkRepository marks;

  public PostSearchUseCase(PostMatchPort matches, SyncMarkRepository marks) {
    this.matches = matches;
    this.marks = marks;
  }

  @Override
  public List<PostHit> search(PostQuery query) {
    var found = matches.match(query);
    // Xét mốc sau khi tìm: mốc trống được lưu trước khi chỉ mục được tạo lại.
    if (marks.find(PostSyncUseCase.SOURCE).filter(SyncMark::isReady).isEmpty()) {
      throw new SearchUnavailableException();
    }
    return found;
  }
}
