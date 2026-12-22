package vt.voyager.user_service.domain.exception;

public class RevocationUnavailableException extends RuntimeException {
  public RevocationUnavailableException(Throwable cause) {
    super("Không kiểm tra được phiên đăng nhập", cause);
  }
}
