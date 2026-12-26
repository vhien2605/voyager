package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng {@code GET /api/places/filters}. {@code areas} deprecated (ADR-009). */
public record PlaceFiltersResponse(
    List<Option> categories,
    List<Option> areas,
    List<Option> provinces,
    List<DestinationOption> destinations) {
  public record Option(String code, String label) {}

  public record DestinationOption(String code, String label, String province) {}
}
