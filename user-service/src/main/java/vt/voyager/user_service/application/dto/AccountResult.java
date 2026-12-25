package vt.voyager.user_service.application.dto;


public record AccountResult(
    java.util.UUID userId, String email, String displayName, String roleLevel, Boolean locked) {
  /** Tài khoản chưa mở app: chỉ biết những gì Keycloak và thao tác vừa làm cho biết. */
  public static AccountResult outsideDirectory(
      java.util.UUID userId, String roleLevel, Boolean locked) {
    return new AccountResult(userId, null, null, roleLevel, locked);
  }

  public static AccountResult from(AccountSummary account) {
    return new AccountResult(
        account.userId().value(),
        account.email(),
        account.displayName(),
        account.roleLevel().name(),
        account.locked());
  }
}
