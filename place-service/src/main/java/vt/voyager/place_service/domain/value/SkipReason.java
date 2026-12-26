package vt.voyager.place_service.domain.value;

/** Lý do một POI bị bỏ qua lúc quét; chỉ được đếm, không lưu dòng (FR-006). */
public enum SkipReason {
  NO_NAME,
  NO_CATEGORY,
  OUT_OF_PROVINCE,
  UNSUPPORTED_GEOMETRY,
  INVALID_DATA
}
