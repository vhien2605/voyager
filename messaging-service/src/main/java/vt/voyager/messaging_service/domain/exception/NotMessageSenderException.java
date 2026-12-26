package vt.voyager.messaging_service.domain.exception;

public class NotMessageSenderException extends RuntimeException {
  public NotMessageSenderException() {
    super("Chỉ người gửi mới thu hồi được tin này");
  }
}
