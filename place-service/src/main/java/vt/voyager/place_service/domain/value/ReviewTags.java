package vt.voyager.place_service.domain.value;

import java.util.EnumSet;
import java.util.List;
import vt.voyager.place_service.domain.exception.InvalidReviewException;

/** Tối đa 5 thẻ, không trùng, giữ theo thứ tự ở D6. */
public record ReviewTags(List<ReviewTag> values) {

  public ReviewTags {
    if (values.size() > 5 || values.stream().distinct().count() != values.size()) {
      throw invalid();
    }
    values = values.stream().sorted().toList();
  }

  /** Dữ liệu thô của người gọi; vắng nghĩa là không có thẻ. */
  public static ReviewTags of(List<String> codes) {
    if (codes == null) {
      return new ReviewTags(List.of());
    }
    var all = EnumSet.allOf(ReviewTag.class);
    return new ReviewTags(
        codes.stream()
            .map(
                code ->
                    all.stream()
                        .filter(t -> t.name().equals(code))
                        .findFirst()
                        .orElseThrow(ReviewTags::invalid))
            .toList());
  }

  private static InvalidReviewException invalid() {
    return new InvalidReviewException("tags", "Chọn tối đa 5 thẻ có trong danh sách");
  }
}
