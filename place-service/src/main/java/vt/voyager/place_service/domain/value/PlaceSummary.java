package vt.voyager.place_service.domain.value;

import java.util.List;
import java.util.Objects;

/** Một dòng trong kết quả tìm: đủ để hiện thẻ Place, không có chi tiết. */
/** {@code thumbKey} là key ảnh nhỏ của ảnh STORED đầu tiên, hoặc {@code null}. */
public record PlaceSummary(
    PlaceId id, String name, Region region, List<PlaceCategory> categories, String thumbKey) {
  public PlaceSummary {
    Objects.requireNonNull(id);
    Objects.requireNonNull(name);
    Objects.requireNonNull(region);
    categories = List.copyOf(categories);
  }
}
