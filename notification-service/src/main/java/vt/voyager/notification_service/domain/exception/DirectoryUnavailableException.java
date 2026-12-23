package vt.voyager.notification_service.domain.exception;

/** Không hỏi được user-service. */
public class DirectoryUnavailableException extends RuntimeException {
  public DirectoryUnavailableException(Throwable cause) {
    super("Chưa lấy được thông tin người dùng", cause);
  }
}
