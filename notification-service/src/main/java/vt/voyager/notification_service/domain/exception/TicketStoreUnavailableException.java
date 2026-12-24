package vt.voyager.notification_service.domain.exception;

public class TicketStoreUnavailableException extends RuntimeException {
  public TicketStoreUnavailableException(Throwable cause) {
    super("Chưa mở được kết nối thời gian thực", cause);
  }
}
