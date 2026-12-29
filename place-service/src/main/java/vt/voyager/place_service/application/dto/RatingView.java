package vt.voyager.place_service.application.dto;

import java.math.BigDecimal;
import java.util.List;
import vt.voyager.place_service.domain.value.Criterion;

/** Điểm của một địa điểm; {@code criteria} luôn đủ bộ hiện tại, theo thứ tự hiện ra. */
public record RatingView(BigDecimal average, int count, List<CriterionAverage> criteria) {

  public record CriterionAverage(Criterion code, BigDecimal average) {}
}
