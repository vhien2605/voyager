package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;

public record AuthorReviewPageResponse(List<Item> items, String nextCursor) {

  /** Một dòng như ở trang địa điểm, thêm địa điểm của nó. */
  public record Item(@JsonUnwrapped ReviewResponse review, Place place) {}

  public record Place(
      String id,
      String name,
      RegionOption province,
      RegionOption destination,
      List<String> categories,
      String thumbnailUrl) {}
}
