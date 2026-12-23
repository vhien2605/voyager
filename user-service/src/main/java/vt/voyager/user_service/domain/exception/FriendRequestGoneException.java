package vt.voyager.user_service.domain.exception;

public class FriendRequestGoneException extends RuntimeException {
  public FriendRequestGoneException() {
    super("Lời mời này không còn nữa");
  }
}
