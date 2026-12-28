package vt.voyager.place_service.adapter.inbound.facade;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewCursor;
import vt.voyager.place_service.application.dto.ReviewSort;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewLevel;
import vt.voyager.place_service.domain.value.ReviewTag;

/** Tham số của hai đường đọc danh sách; tên lạ hay giá trị lạ đều là 400. */
final class ReviewListParams {
  private static final Set<String> NAMES =
      Set.of("sort", "level", "photos", "tag", "cursor", "size");

  private ReviewListParams() {}

  static ReviewCriteria parse(PlaceId placeId, Map<String, String> params) {
    params.keySet().stream()
        .filter(name -> !NAMES.contains(name))
        .findAny()
        .ifPresent(
            name -> {
              throw invalid(name);
            });
    var sort = value(params, "sort", ReviewSort.class);
    var wanted = sort == null ? ReviewSort.HELPFUL : sort;
    String text = params.get("cursor");
    ReviewCursor cursor = null;
    if (text != null) {
      // Con trỏ của cách xếp khác chỉ tới một chỗ vô nghĩa.
      cursor =
          ReviewCursor.decode(text)
              .filter(it -> it.sort() == wanted)
              .orElseThrow(() -> invalid("cursor"));
    }
    return new ReviewCriteria(
        placeId,
        wanted,
        value(params, "level", ReviewLevel.class),
        photos(params.get("photos")),
        value(params, "tag", ReviewTag.class),
        cursor,
        size(params.get("size")));
  }

  private static <E extends Enum<E>> E value(
      Map<String, String> params, String name, Class<E> type) {
    String raw = params.get(name);
    if (raw == null) {
      return null;
    }
    return Arrays.stream(type.getEnumConstants())
        .filter(it -> it.name().equals(raw))
        .findFirst()
        .orElseThrow(() -> invalid(name));
  }

  private static boolean photos(String raw) {
    if (raw == null || raw.equals("false")) {
      return false;
    }
    if (raw.equals("true")) {
      return true;
    }
    throw invalid("photos");
  }

  private static int size(String raw) {
    if (raw == null) {
      return 10;
    }
    if (raw.matches("[1-9]|1[0-9]|20")) {
      return Integer.parseInt(raw);
    }
    throw invalid("size");
  }

  private static InvalidReviewException invalid(String field) {
    return new InvalidReviewException(field, "Tham số không hợp lệ: " + field);
  }
}
