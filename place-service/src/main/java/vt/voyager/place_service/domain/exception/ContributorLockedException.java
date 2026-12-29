package vt.voyager.place_service.domain.exception;

public class ContributorLockedException extends RuntimeException {
  public ContributorLockedException() {
    super("Tài khoản đang bị khoá");
  }
}
