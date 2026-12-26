package vt.voyager.place_service.domain.exception;

/** Nguồn ảnh hoặc storage không dùng được; message là lý do ghi vào {@code last_error}. */
public class PhotoUnavailableException extends RuntimeException {
  public PhotoUnavailableException(String reason) {
    super(reason);
  }

  public PhotoUnavailableException(String reason, Throwable cause) {
    super(reason, cause);
  }
}
