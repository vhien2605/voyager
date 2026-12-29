package vt.voyager.place_service.domain.exception;

public class UploadStorageUnavailableException extends RuntimeException {
  public UploadStorageUnavailableException(Throwable cause) {
    super("Kho file tải lên không trả lời", cause);
  }
}
