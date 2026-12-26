package vt.voyager.messaging_service.domain.exception;

/** Không được xem, không tồn tại, đã xoá, người đăng bị khoá: một lỗi duy nhất, để không lộ gì. */
public class PostUnavailableException extends RuntimeException {
  public PostUnavailableException() {
    super("Bài viết không còn xem được");
  }
}
