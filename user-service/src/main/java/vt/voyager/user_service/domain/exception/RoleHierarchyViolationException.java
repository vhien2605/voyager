package vt.voyager.user_service.domain.exception;

public class RoleHierarchyViolationException extends RuntimeException {
  public RoleHierarchyViolationException() {
    super("Không đủ cấp bậc cho thao tác này");
  }
}
