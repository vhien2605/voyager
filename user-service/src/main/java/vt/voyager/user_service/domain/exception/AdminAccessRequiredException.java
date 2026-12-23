package vt.voyager.user_service.domain.exception;

public class AdminAccessRequiredException extends RuntimeException {
  public AdminAccessRequiredException() {
    super("Cần quyền quản trị");
  }
}
