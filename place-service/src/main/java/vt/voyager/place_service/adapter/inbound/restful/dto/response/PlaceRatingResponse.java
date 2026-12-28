package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record PlaceRatingResponse(BigDecimal average, int count, List<Criterion> criteria) {

  public record Criterion(String code, BigDecimal average) {}
}
