package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng {@code GET /api/places/filters}. */
public record PlaceFiltersResponse(List<Option> categories, List<Option> areas) {
  public record Option(String code, String label) {}
}
