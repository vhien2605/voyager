package vt.voyager.media_worker.domain.exception;

/** Xử lý quá thời gian cho phép; không thử lại. */
public class VideoTimeoutException extends RuntimeException {
  public VideoTimeoutException(String message) {
    super(message);
  }
}
