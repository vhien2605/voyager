package vt.voyager.community_service.domain.exception;

/** Xem được bài nhưng không phải người đăng. */
public class NotPostAuthorException extends RuntimeException {
  public NotPostAuthorException() {
    super("Chỉ người đăng làm được việc này");
  }
}
