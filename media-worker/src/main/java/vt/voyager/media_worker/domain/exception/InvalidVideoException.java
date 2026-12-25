package vt.voyager.media_worker.domain.exception;

/** File hỏng, không có hình hoặc không được phép; thử lại cũng không khá hơn. */
public class InvalidVideoException extends RuntimeException {
  public InvalidVideoException(String message) {
    super(message);
  }
}
