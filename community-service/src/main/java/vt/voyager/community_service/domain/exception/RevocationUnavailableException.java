package vt.voyager.community_service.domain.exception;

public class RevocationUnavailableException extends RuntimeException {
  public RevocationUnavailableException(Throwable cause) {
    super("Chưa kiểm tra được phiên đăng nhập", cause);
  }
}
