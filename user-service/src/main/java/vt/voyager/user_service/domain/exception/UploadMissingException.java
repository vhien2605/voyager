package vt.voyager.user_service.domain.exception;

public class UploadMissingException extends RuntimeException {
  public UploadMissingException() {
    super("Chưa có file được tải lên");
  }
}
