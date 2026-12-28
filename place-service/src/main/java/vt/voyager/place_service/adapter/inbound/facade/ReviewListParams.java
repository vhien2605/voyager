package vt.voyager.place_service.adapter.inbound.facade;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import vt.voyager.place_service.application.dto.AuthorReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewCursor;
import vt.voyager.place_service.application.dto.ReviewSort;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewLevel;
import vt.voyager.place_service.domain.value.ReviewTag;
import vt.voyager.place_service.domain.value.UserId;

/** Tham số của hai đường đọc danh sách; tên lạ hay giá trị lạ đều là 400. */
final class ReviewListParams {
  private static final Set<String> NAMES =
      Set.of("sort", "level", "photos", "tag", "cursor", "size");
  private static final Set<String> AUTHOR_NAMES = Set.of("authorId", "sort", "cursor", "size");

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
    return new ReviewCriteria(
        placeId,
        wanted,
        value(params, "level", ReviewLevel.class),
        photos(params.get("photos")),
        value(params, "tag", ReviewTag.class),
        cursor(params.get("cursor"), wanted),
        size(params.get("size")));
  }

  static AuthorReviewCriteria parseByAuthor(Map<String, String> params) {
    params.keySet().stream()
        .filter(name -> !AUTHOR_NAMES.contains(name))
        .findAny()
        .ifPresent(
            name -> {
              throw invalid(name);
            });
    UUID author;
    try {
      author = UUID.fromString(params.get("authorId"));
    } catch (IllegalArgumentException e) {
      throw invalid("authorId");
    }
    var sort = value(params, "sort", ReviewSort.class);
    var wanted = sort == null ? ReviewSort.NEWEST : sort;
    if (wanted != ReviewSort.NEWEST && wanted != ReviewSort.HIGHEST) {
      throw invalid("sort");
    }
    return new AuthorReviewCriteria(
        new UserId(author), wanted, cursor(params.get("cursor"), wanted), size(params.get("size")));
  }

  /** Con trỏ của cách xếp khác chỉ tới một chỗ vô nghĩa. */
  private static ReviewCursor cursor(String text, ReviewSort sort) {
    if (text == null) {
      return null;
    }
    return ReviewCursor.decode(text)
        .filter(it -> it.sort() == sort)
        .orElseThrow(() -> invalid("cursor"));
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
