package vt.voyager.place_service.application.dto;

import java.util.List;

/** Ảnh provider cho client; {@code url} có hạn ngắn và không được lưu (ADR-006). */
public record ProviderPhotoResult(
    String url, int widthPx, int heightPx, List<Attribution> attributions) {

  public record Attribution(String displayName, String uri) {}
}
