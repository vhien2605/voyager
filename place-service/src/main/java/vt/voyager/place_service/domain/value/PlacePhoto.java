package vt.voyager.place_service.domain.value;

import java.util.Objects;
import java.util.UUID;

/**
 * Ảnh CC đã lưu trong bucket, kèm đủ ghi công (RULE-05). {@code license} là mã SPDX đã được DB
 * kiểm (RULE-16).
 */
public record PlacePhoto(
    UUID id,
    int position,
    String source,
    String sourcePageUrl,
    String author,
    String license,
    String licenseUrl,
    String thumbKey,
    String displayKey) {
  public PlacePhoto {
    Objects.requireNonNull(id);
    Objects.requireNonNull(thumbKey);
    Objects.requireNonNull(displayKey);
  }
}
