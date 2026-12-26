package vt.voyager.place_service.domain.value;

/** Trạng thái Google Link (place-coverage ADR-022). */
public enum GoogleLinkStatus {
  PENDING,
  LINKED,
  NO_MATCH,
  AMBIGUOUS,
  CONFLICT,
  FAILED
}
