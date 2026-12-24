package vt.voyager.user_service.domain.exception;

public class TicketNotFoundException extends RuntimeException {
  public TicketNotFoundException() {
    super("Không có ticket tải ảnh");
  }
}
