package vt.voyager.place_service.domain.value;

/** Lý do một Photo Candidate bị từ chối (RULE-11…RULE-15). */
public enum RejectReason {
  LICENSE,
  NO_AUTHOR,
  NOT_FOUND,
  UNSUPPORTED_MEDIA,
  HOST,
  DUPLICATE,
  LIMIT
}
