package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Hợp đồng {@code GET /api/places/{placeId}/provider-photos} (03-design.md). */
public record ProviderPhotosResponse(List<Photo> photos) {
  public record Photo(String url, int widthPx, int heightPx, List<Attribution> attributions) {}

  public record Attribution(String displayName, String uri) {}
}
