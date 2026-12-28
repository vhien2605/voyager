package vt.voyager.place_service.application.port.outbound;

import java.util.Set;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewSlice;
import vt.voyager.place_service.domain.value.UserId;

public interface ReviewQueryPort {
  /** Đánh giá đang hiện, bỏ những người viết trong {@code excluded}; trang luôn đủ dòng. */
  ReviewSlice page(ReviewCriteria criteria, Set<UserId> excluded);
}
