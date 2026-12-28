package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng {@code GET /api/places} (bảng operation ở 03-design.md). */
public record PlacePageResponse(List<Item> items, int page, int size, long total) {
  public record Item(
      String id,
      String name,
      String area,
      RegionOption province,
      RegionOption destination,
      List<String> categories,
      String thumbnailUrl,
      List<String> dataSources,
      RatingSummaryResponse rating) {}
}
