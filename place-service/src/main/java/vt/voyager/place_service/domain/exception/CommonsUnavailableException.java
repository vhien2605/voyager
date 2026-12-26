package vt.voyager.place_service.domain.exception;

/** Commons lỗi khác 429/503 (mạng, HTTP khác 200, body hỏng): tính một lượt (RULE-19). */
public class CommonsUnavailableException extends RuntimeException {
  public CommonsUnavailableException(String message) {
    super(message);
  }

  public CommonsUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
