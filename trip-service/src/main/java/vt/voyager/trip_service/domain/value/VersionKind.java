package vt.voyager.trip_service.domain.value;

/** Cách một Itinerary Version được tạo: lưu tay, hoặc tự lưu ngay trước khi khôi phục (RULE-13). */
public enum VersionKind {
  MANUAL,
  BEFORE_RESTORE
}
