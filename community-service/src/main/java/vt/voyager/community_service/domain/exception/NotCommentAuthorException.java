package vt.voyager.community_service.domain.exception;

public class NotCommentAuthorException extends RuntimeException {
  public NotCommentAuthorException() {
    super("Bạn không sửa hay xoá được bình luận này");
  }
}
