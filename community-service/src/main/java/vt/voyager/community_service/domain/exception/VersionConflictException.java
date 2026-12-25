package vt.voyager.community_service.domain.exception;

public class VersionConflictException extends RuntimeException {
  public VersionConflictException() {
    super("Nhóm đã được đổi, hãy tải lại");
  }
}
