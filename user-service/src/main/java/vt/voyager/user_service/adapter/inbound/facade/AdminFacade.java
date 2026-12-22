package vt.voyager.user_service.adapter.inbound.facade;

import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AccountPageResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AccountResponse;
import vt.voyager.user_service.application.dto.AccountResult;
import vt.voyager.user_service.application.dto.ChangeAccountRoleCommand;
import vt.voyager.user_service.application.dto.ChangeAccountStatusCommand;
import vt.voyager.user_service.application.dto.SearchAccountsQuery;
import vt.voyager.user_service.application.port.inbound.AdministrationPort;
import vt.voyager.user_service.domain.exception.AdminAccessRequiredException;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;
import vt.voyager.user_service.domain.exception.RoleHierarchyViolationException;

/** Thao tác bị từ chối hay thất bại vẫn phải giữ lại dòng audit, nên không rollback. */
@Component
@RequiredArgsConstructor
@Transactional(
    noRollbackFor = {
      AdminAccessRequiredException.class,
      RoleHierarchyViolationException.class,
      IdentityProviderUnavailableException.class,
      RevocationUnavailableException.class
    })
public class AdminFacade {
  private final AdministrationPort administration;

  public AccountPageResponse search(
      UUID actor, Set<String> roles, String text, int page, int size) {
    var result = administration.search(new SearchAccountsQuery(actor, roles, text, page, size));
    return new AccountPageResponse(
        result.items().stream().map(AdminFacade::toResponse).toList(),
        result.page(),
        result.size(),
        result.total());
  }

  public AccountResponse changeStatus(UUID actor, Set<String> roles, UUID target, Boolean locked) {
    return toResponse(
        administration.changeStatus(
            new ChangeAccountStatusCommand(actor, roles, target, locked)));
  }

  public AccountResponse changeRole(
      UUID actor, Set<String> roles, UUID target, String role, boolean grant) {
    return toResponse(
        administration.changeRole(
            new ChangeAccountRoleCommand(actor, roles, target, role, grant)));
  }

  public void recordRoleLevel(UUID userId, Set<String> roles) {
    administration.recordRoleLevel(userId, roles);
  }

  private static AccountResponse toResponse(AccountResult account) {
    return new AccountResponse(
        account.userId(),
        account.email(),
        account.displayName(),
        account.roleLevel(),
        account.locked());
  }
}
