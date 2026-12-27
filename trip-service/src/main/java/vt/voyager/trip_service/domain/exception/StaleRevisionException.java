package vt.voyager.trip_service.domain.exception;

/** {@code If-Match} không bằng Revision hiện tại (RULE-17); trả 412 kèm {@code currentRevision}. */
public class StaleRevisionException extends RuntimeException {
  private final long currentRevision;

  public StaleRevisionException(long currentRevision) {
    super("STALE_REVISION");
    this.currentRevision = currentRevision;
  }

  public long currentRevision() {
    return currentRevision;
  }
}
