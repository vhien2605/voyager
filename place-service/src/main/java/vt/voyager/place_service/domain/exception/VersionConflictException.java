package vt.voyager.place_service.domain.exception;

public class VersionConflictException extends RuntimeException {
  public VersionConflictException() {
    super("Đánh giá đã có bản mới hơn");
  }
}
