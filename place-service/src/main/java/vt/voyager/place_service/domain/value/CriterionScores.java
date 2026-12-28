package vt.voyager.place_service.domain.value;

import java.util.LinkedHashMap;
import java.util.Map;
import vt.voyager.place_service.domain.exception.InvalidReviewException;

/** Số sao của đủ đúng một bộ tiêu chí, mỗi sao là số nguyên 1 đến 5. */
public record CriterionScores(CriteriaSet set, Map<Criterion, Integer> stars) {

  public CriterionScores {
    var ordered = new LinkedHashMap<Criterion, Integer>();
    for (Criterion criterion : set.criteria()) {
      Integer value = stars.get(criterion);
      if (value == null || value < 1 || value > 5) {
        throw invalid();
      }
      ordered.put(criterion, value);
    }
    if (stars.size() != ordered.size()) {
      throw invalid();
    }
    stars = java.util.Collections.unmodifiableMap(ordered);
  }

  /** Dữ liệu thô của người gọi: khoá là mã tiêu chí, giá trị phải là số nguyên. */
  public static CriterionScores of(CriteriaSet set, Map<String, ?> raw) {
    if (raw == null) {
      throw invalid();
    }
    var stars = new LinkedHashMap<Criterion, Integer>();
    for (var entry : raw.entrySet()) {
      Criterion criterion =
          set.criteria().stream()
              .filter(c -> c.name().equals(entry.getKey()))
              .findFirst()
              .orElseThrow(CriterionScores::invalid);
      if (!(entry.getValue() instanceof Integer value)) {
        throw invalid();
      }
      stars.put(criterion, value);
    }
    return new CriterionScores(set, stars);
  }

  /** Trung bình sao × 20 (20 đến 100); bộ 4 hoặc 5 tiêu chí nên luôn nguyên. */
  public int level() {
    return stars.values().stream().mapToInt(Integer::intValue).sum() * 20 / stars.size();
  }

  private static InvalidReviewException invalid() {
    return new InvalidReviewException("scores", "Hãy chấm đủ từng tiêu chí, mỗi tiêu chí từ 1 đến 5 sao");
  }
}
