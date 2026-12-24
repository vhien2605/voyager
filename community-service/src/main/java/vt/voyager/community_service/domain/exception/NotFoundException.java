package vt.voyager.community_service.domain.exception;

/** Người ngoài và thứ không tồn tại dùng chung một lỗi, để không lộ gì. */
public class NotFoundException extends RuntimeException {
  public NotFoundException() {
    super("Không tìm thấy");
  }
}
