package vt.voyager.place_service.domain.value;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Báo cáo ảnh nội bộ (FR-009): mọi khoá luôn có mặt, thiếu thì là 0. Map giữ thứ tự khai báo enum.
 */
public record PhotoCoverage(
    Map<PhotoCandidateSource, Map<PhotoCandidateStatus, Long>> candidates,
    Map<PhotoCategoryStatus, Long> categories,
    Map<RejectReason, Long> rejected,
    List<CuratedUnlinked> curatedUnlinked,
    boolean googleEnabled,
    Map<GoogleLinkStatus, Long> googleLinks) {

  /** Điền 0 cho mọi giá trị enum chưa có số đếm. */
  public static <E extends Enum<E>> Map<E, Long> complete(Class<E> type, Map<E, Long> counts) {
    Map<E, Long> all = new EnumMap<>(type);
    for (E value : type.getEnumConstants()) {
      all.put(value, counts.getOrDefault(value, 0L));
    }
    return all;
  }
}
