package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;

public record PhotoUploadResponse(List<Item> items) {
  public record Item(String photoId, String uploadUrl, Instant expiresAt) {}
}
