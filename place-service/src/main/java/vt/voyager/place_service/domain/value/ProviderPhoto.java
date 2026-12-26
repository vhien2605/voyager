package vt.voyager.place_service.domain.value;

import java.util.List;

/**
 * Ảnh lấy từ provider lúc người dùng xem; không lưu. Chỉ có URL ngắn hạn, kích thước và ghi công
 * (RULE-08): không có tên ảnh hay mã Place của provider.
 */
public record ProviderPhoto(String url, int widthPx, int heightPx, List<Attribution> attributions) {
  public ProviderPhoto {
    attributions = List.copyOf(attributions);
  }

  /** Ghi công bắt buộc của provider; {@code uri} có thể trống. */
  public record Attribution(String displayName, String uri) {}
}
