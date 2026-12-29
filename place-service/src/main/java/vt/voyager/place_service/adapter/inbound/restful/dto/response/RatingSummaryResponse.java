package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.math.BigDecimal;
import vt.voyager.place_service.domain.value.RatingSummary;

public record RatingSummaryResponse(BigDecimal average, int count) {

  /** null khi chưa có đánh giá. */
  public static RatingSummaryResponse of(RatingSummary rating) {
    return rating == null ? null : new RatingSummaryResponse(rating.average(), rating.count());
  }
}
