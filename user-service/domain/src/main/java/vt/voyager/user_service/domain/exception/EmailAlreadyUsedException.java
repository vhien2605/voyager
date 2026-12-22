package vt.voyager.user_service.domain.exception;

public class EmailAlreadyUsedException extends RuntimeException {
  public EmailAlreadyUsedException() {
    super("Email đã thuộc về một tài khoản khác");
  }
}
