package vt.voyager.media_worker.domain.exception;

/** Service đang dừng giữa chừng: message phải quay về hàng. */
public class ProcessingStoppedException extends RuntimeException {
  public ProcessingStoppedException(String message) {
    super(message);
  }
}
