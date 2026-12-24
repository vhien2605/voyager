package vt.voyager.user_service.domain.exception;

public class ProfileNotFoundException extends RuntimeException {
  public ProfileNotFoundException() {
    super("Không có hồ sơ");
  }
}
