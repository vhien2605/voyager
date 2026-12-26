package vt.voyager.place_service.domain.value;

import java.util.List;

/** Một trang kết quả tìm; {@code total} là số Place khớp trên mọi trang. */
public record PlacePage(List<PlaceSummary> items, long total) {
  public PlacePage {
    items = List.copyOf(items);
  }
}
