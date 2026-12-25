package vt.voyager.community_service.domain.exception;

public class NotPostAuthorException extends RuntimeException {
  public NotPostAuthorException() {
    super("Chỉ người đăng làm được việc này");
  }
}
