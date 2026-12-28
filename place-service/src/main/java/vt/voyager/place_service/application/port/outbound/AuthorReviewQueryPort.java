package vt.voyager.place_service.application.port.outbound;

import java.util.Collection;
import java.util.Map;
import vt.voyager.place_service.application.dto.AuthorReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewSlice;
import vt.voyager.place_service.application.dto.ReviewedPlace;
import vt.voyager.place_service.domain.value.PlaceId;

public interface AuthorReviewQueryPort {
  /** Đánh giá đang hiện của một người. */
  ReviewSlice page(AuthorReviewCriteria criteria);

  /** {@code thumbnailUrl} ở đây còn là khoá file trong kho. */
  Map<PlaceId, ReviewedPlace> places(Collection<PlaceId> ids);
}
