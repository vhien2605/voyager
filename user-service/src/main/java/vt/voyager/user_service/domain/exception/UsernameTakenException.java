package vt.voyager.user_service.domain.exception;

public class UsernameTakenException extends RuntimeException {
  public UsernameTakenException() {
    super("Tên này đã có người dùng hoặc đang được giữ");
  }
}
