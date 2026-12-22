package vt.voyager.user_service.application.dto;

import vt.voyager.user_service.domain.value.AccountSummary;

public record AccountResult(
    java.util.UUID userId, String email, String displayName, String roleLevel, boolean locked) {
  public static AccountResult from(AccountSummary account) {
    return new AccountResult(
        account.userId().value(),
        account.email(),
        account.displayName(),
        account.roleLevel().name(),
        account.locked());
  }
}
