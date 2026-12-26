package vt.voyager.community_service.domain.exception;

/** Bài của chính mình đang chờ vào chỉ mục tìm kiếm, hoặc đã huỷ vì không vào được. */
public class PostPublishingException extends RuntimeException {
  public PostPublishingException() {
    super("Bài chưa đăng xong, hãy đợi hoặc đăng lại");
  }
}
