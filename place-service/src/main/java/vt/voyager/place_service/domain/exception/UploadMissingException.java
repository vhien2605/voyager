package vt.voyager.place_service.domain.exception;

public class UploadMissingException extends RuntimeException {
  public UploadMissingException() {
    super("Ảnh chưa được tải lên");
  }
}
