package vt.voyager.trip_service.domain.value;

/** Vòng đời Trip (mục 6 của 05-srs, RULE-03). */
public enum TripStatus {
  DRAFT,
  PLANNING,
  CONFIRMED,
  IN_PROGRESS,
  COMPLETED,
  CANCELLED;

  /** RULE-05: sửa được khi chưa ở trạng thái cuối. */
  public boolean editable() {
    return this != COMPLETED && this != CANCELLED;
  }

  /** RULE-06: xoá được khi còn nháp hoặc đã huỷ. */
  public boolean deletable() {
    return this == DRAFT || this == CANCELLED;
  }

  /** Chuyển do OWNER chọn. {@code IN_PROGRESS} và {@code COMPLETED} chỉ do job đặt. */
  public boolean canTransition(TripStatus target) {
    return switch (target) {
      case PLANNING -> this == DRAFT || this == CONFIRMED;
      case DRAFT, CONFIRMED -> this == PLANNING;
      case CANCELLED -> editable();
      case IN_PROGRESS, COMPLETED -> false;
    };
  }
}
