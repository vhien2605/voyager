package vt.voyager.messaging_service.domain.exception;

public class NotGroupAdminException extends RuntimeException {
  public NotGroupAdminException() {
    super("Chỉ Group admin làm được việc này");
  }
}
