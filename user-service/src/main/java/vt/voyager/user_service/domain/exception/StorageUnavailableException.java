package vt.voyager.user_service.domain.exception;

public class StorageUnavailableException extends RuntimeException {
  public StorageUnavailableException(Throwable cause) {
    super("Kho ảnh đang không dùng được", cause);
  }
}
