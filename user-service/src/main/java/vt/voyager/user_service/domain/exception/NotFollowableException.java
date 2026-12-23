package vt.voyager.user_service.domain.exception;

public class NotFollowableException extends RuntimeException {
  public NotFollowableException() {
    super("Người này không cho theo dõi");
  }
}
