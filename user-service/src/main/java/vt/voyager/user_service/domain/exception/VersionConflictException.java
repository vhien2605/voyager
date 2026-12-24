package vt.voyager.user_service.domain.exception;

public class VersionConflictException extends RuntimeException {
  public VersionConflictException() {
    super("Dữ liệu đã được sửa ở nơi khác, hãy tải lại rồi lưu");
  }
}
