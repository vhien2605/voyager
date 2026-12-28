package vt.voyager.place_service.domain.exception;

/** user-service không trả lời danh sách tài khoản bị khoá. */
public class AccountDirectoryUnavailableException extends RuntimeException {
  public AccountDirectoryUnavailableException(Throwable cause) {
    super("Chưa hỏi được user-service", cause);
  }
}
