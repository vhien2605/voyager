package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.RankedPosts;
import vt.voyager.recommend_service.domain.value.Signals;

/** Chỗ thay bộ chấm điểm (M12): nhận tín hiệu, trả mã bài đã xếp. */
public interface RankerPort {

  RankedPosts rank(
      Signals signals, List<UUID> excludedAuthorIds, List<UUID> excludedPostIds, int size);
}
