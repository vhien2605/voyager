package vt.voyager.trip_service.adapter.inbound.restful;

/** Lệnh ghi thiếu {@code If-Match} (RULE-17); trả 428. */
public class MissingIfMatchException extends RuntimeException {
  public MissingIfMatchException() {
    super("PRECONDITION_REQUIRED");
  }
}
