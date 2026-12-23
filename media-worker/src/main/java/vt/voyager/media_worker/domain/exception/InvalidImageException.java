package vt.voyager.media_worker.domain.exception;

/** File hỏng hoặc không được phép; thử lại cũng không khá hơn. */
public class InvalidImageException extends RuntimeException {
  public InvalidImageException(String message) {
    super(message);
  }
}
