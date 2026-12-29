package vt.voyager.place_service.domain.value;

import java.math.BigDecimal;

/** Điểm hiện ra (một số lẻ) và số đánh giá, ở nơi đã có đánh giá. */
public record RatingSummary(BigDecimal average, int count) {}
