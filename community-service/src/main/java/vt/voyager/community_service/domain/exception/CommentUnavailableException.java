package vt.voyager.community_service.domain.exception;

/** Không được xem, không tồn tại, đã xoá, người viết bị khoá: một lỗi duy nhất, để không lộ gì. */
public class CommentUnavailableException extends RuntimeException {
  public CommentUnavailableException() {
    super("Bình luận không còn xem được");
  }
}
