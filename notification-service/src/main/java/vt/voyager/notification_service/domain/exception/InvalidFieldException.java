package vt.voyager.notification_service.domain.exception;

public class InvalidFieldException extends RuntimeException {
  private final String field;

  public InvalidFieldException(String field) {
    super("Giá trị không hợp lệ: " + field);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
