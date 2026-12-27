package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng {@code GET /api/places/regions} (ADR-030 của trip-core). */
public record RegionsResponse(List<Region> provinces, List<DestinationRegion> destinations) {
  public record Region(String code, String name) {}

  public record DestinationRegion(String code, String name, String provinceCode) {}
}
