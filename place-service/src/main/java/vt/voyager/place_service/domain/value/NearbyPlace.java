package vt.voyager.place_service.domain.value;

import java.util.Objects;

/**
 * Một Place đã có, dùng làm dữ liệu cho {@link MatchPolicy}. {@code osmRef} là ref OSM hiện có
 * hoặc {@code null}; {@code similarity} là độ giống {@code pg_trgm} giữa {@code nameKey} và tên đã
 * fold của candidate (0 khi không tính).
 */
public record NearbyPlace(
    PlaceId id, String nameKey, boolean seed, Coordinates coordinates, String osmRef, double similarity) {
  public NearbyPlace {
    Objects.requireNonNull(id);
    Objects.requireNonNull(nameKey);
  }
}
