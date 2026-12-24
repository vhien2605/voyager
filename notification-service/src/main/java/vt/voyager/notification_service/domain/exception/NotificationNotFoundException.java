package vt.voyager.notification_service.domain.exception;

public class NotificationNotFoundException extends RuntimeException {
  public NotificationNotFoundException() {
    super("Không tìm thấy thông báo");
  }
}
