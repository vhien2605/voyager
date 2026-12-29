package vt.voyager.place_service.domain.exception;

/** user-service không trả lời câu hỏi người xem có xem được hồ sơ không. */
public class ProfileAccessUnavailableException extends RuntimeException {
  public ProfileAccessUnavailableException(Throwable cause) {
    super("Chưa hỏi được user-service", cause);
  }
}
