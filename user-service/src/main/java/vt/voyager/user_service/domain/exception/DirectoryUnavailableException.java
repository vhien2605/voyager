package vt.voyager.user_service.domain.exception;

public class DirectoryUnavailableException extends RuntimeException {
  public DirectoryUnavailableException(Throwable cause) {
    super("Không ghi được danh bạ tài khoản", cause);
  }
}
