package vt.voyager.community_service.domain.exception;

public class GroupFullException extends RuntimeException {
  public GroupFullException() {
    super("Nhóm đã đủ 50 người");
  }
}
