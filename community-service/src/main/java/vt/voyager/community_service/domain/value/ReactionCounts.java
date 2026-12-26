package vt.voyager.community_service.domain.value;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Số thật của từng loại cảm xúc; loại nào cũng có mặt. */
public record ReactionCounts(Map<ReactionKind, Integer> counts) {
  public static final ReactionCounts NONE = new ReactionCounts(Map.of());

  public ReactionCounts {
    var all = new EnumMap<ReactionKind, Integer>(ReactionKind.class);
    for (var kind : ReactionKind.values()) {
      all.put(kind, counts.getOrDefault(kind, 0));
    }
    counts = Collections.unmodifiableMap(all);
  }

  /** Số mới khi một người đổi từ {@code before} sang {@code after}; {@code null} là không có. */
  public ReactionCounts moved(ReactionKind before, ReactionKind after) {
    var next = new EnumMap<ReactionKind, Integer>(counts);
    // Số âm nghĩa là cột đếm đã lệch khỏi số dòng: dừng, không che đi.
    if (before != null && next.merge(before, -1, Integer::sum) < 0) {
      throw new IllegalStateException("Số cảm xúc không được âm");
    }
    if (after != null) {
      next.merge(after, 1, Integer::sum);
    }
    return new ReactionCounts(next);
  }

  public int of(ReactionKind kind) {
    return counts.get(kind);
  }

  public int total() {
    return counts.values().stream().mapToInt(Integer::intValue).sum();
  }
}
