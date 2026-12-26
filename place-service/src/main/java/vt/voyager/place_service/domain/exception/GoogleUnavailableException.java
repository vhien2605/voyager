package vt.voyager.place_service.domain.exception;

/** Google lỗi khác 429/503: tính một lượt (RULE-19). */
public class GoogleUnavailableException extends RuntimeException {
  public GoogleUnavailableException(String message) {
    super(message);
  }

  public GoogleUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
