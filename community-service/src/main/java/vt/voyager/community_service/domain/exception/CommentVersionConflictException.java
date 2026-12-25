package vt.voyager.community_service.domain.exception;

public class CommentVersionConflictException extends RuntimeException {
  public CommentVersionConflictException() {
    super("Bình luận đã được sửa, hãy tải lại");
  }
}
