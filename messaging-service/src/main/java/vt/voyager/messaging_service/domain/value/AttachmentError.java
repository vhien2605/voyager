package vt.voyager.messaging_service.domain.value;

/** Vì sao media-worker không làm được file. */
public enum AttachmentError {
  INVALID_FILE,
  TOO_MANY_PIXELS,
  TOO_LONG,
  PROCESSING_FAILED
}
