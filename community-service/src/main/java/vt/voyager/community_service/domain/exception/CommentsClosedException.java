package vt.voyager.community_service.domain.exception;

public class CommentsClosedException extends RuntimeException {
  public CommentsClosedException() {
    super("Người đăng đã tắt bình luận");
  }
}
