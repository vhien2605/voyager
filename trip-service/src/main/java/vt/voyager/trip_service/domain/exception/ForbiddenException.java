package vt.voyager.trip_service.domain.exception;

/** Thành viên không có quyền với thao tác (RULE-02); trả 403. */
public class ForbiddenException extends RuntimeException {
  public ForbiddenException() {
    super("FORBIDDEN");
  }
}
