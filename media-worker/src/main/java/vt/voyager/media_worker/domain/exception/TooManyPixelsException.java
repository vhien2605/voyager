package vt.voyager.media_worker.domain.exception;

public class TooManyPixelsException extends InvalidImageException {
  public TooManyPixelsException() {
    super("Ảnh quá lớn");
  }
}
