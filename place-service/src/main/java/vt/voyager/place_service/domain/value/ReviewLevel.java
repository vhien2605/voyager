package vt.voyager.place_service.domain.value;

/** Ba nhóm để lọc theo mức của một đánh giá, trung bình sao × 20 (D14). */
public enum ReviewLevel {
  POSITIVE(80, 100),
  NEUTRAL(60, 79),
  NEGATIVE(20, 59);

  private final int lowest;
  private final int highest;

  ReviewLevel(int lowest, int highest) {
    this.lowest = lowest;
    this.highest = highest;
  }

  public int lowest() {
    return lowest;
  }

  public int highest() {
    return highest;
  }
}
