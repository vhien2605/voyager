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

  public int of(ReactionKind kind) {
    return counts.get(kind);
  }

  public int total() {
    return counts.values().stream().mapToInt(Integer::intValue).sum();
  }
}
