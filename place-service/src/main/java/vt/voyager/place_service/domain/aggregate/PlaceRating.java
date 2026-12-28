package vt.voyager.place_service.domain.aggregate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.Map;
import vt.voyager.place_service.domain.value.Criterion;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PlaceId;

/** Tổng của mọi đánh giá đang hiện ở một địa điểm; toàn số nguyên nên không trôi sai số. */
public class PlaceRating {

  /** Số lượt chấm và tổng sao của một tiêu chí. */
  public record Tally(int count, int starSum) {
    private Tally plus(int countDelta, int starDelta) {
      return new Tally(count + countDelta, starSum + starDelta);
    }
  }

  private final PlaceId placeId;
  private final Map<Criterion, Tally> tallies = new EnumMap<>(Criterion.class);
  private int count;
  private long levelSum;

  public PlaceRating(PlaceId placeId, int count, long levelSum, Map<Criterion, Tally> tallies) {
    this.placeId = placeId;
    this.count = count;
    this.levelSum = levelSum;
    this.tallies.putAll(tallies);
  }

  public static PlaceRating empty(PlaceId placeId) {
    return new PlaceRating(placeId, 0, 0, Map.of());
  }

  public void add(CriterionScores scores) {
    apply(scores, 1);
  }

  public void remove(CriterionScores scores) {
    apply(scores, -1);
  }

  public void replace(CriterionScores old, CriterionScores next) {
    remove(old);
    add(next);
  }

  private void apply(CriterionScores scores, int sign) {
    count += sign;
    levelSum += sign * scores.level();
    scores
        .stars()
        .forEach(
            (criterion, stars) -> {
              var next =
                  tallies.getOrDefault(criterion, new Tally(0, 0)).plus(sign, sign * stars);
              if (next.count() == 0) {
                tallies.remove(criterion);
              } else {
                tallies.put(criterion, next);
              }
            });
  }

  /** Điểm hiện ra, một chữ số, nửa thì lên; null khi chưa có đánh giá. */
  public BigDecimal average() {
    return count == 0 ? null : oneDecimal(levelSum, 20L * count);
  }

  public BigDecimal average(Criterion criterion) {
    var tally = tallies.get(criterion);
    return tally == null ? null : oneDecimal(tally.starSum(), tally.count());
  }

  private static BigDecimal oneDecimal(long sum, long divisor) {
    return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(divisor), 1, RoundingMode.HALF_UP);
  }

  public PlaceId placeId() {
    return placeId;
  }

  public int count() {
    return count;
  }

  public long levelSum() {
    return levelSum;
  }

  public Map<Criterion, Tally> tallies() {
    return java.util.Collections.unmodifiableMap(tallies);
  }
}
