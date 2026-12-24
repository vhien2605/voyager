package vt.voyager.user_service.application.port.inbound;

import java.util.Set;
import java.util.UUID;
import vt.voyager.user_service.application.dto.AccountPageResult;
import vt.voyager.user_service.application.dto.AccountResult;
import vt.voyager.user_service.application.dto.ChangeAccountRoleCommand;
import vt.voyager.user_service.application.dto.ChangeAccountStatusCommand;
import vt.voyager.user_service.application.dto.SearchAccountsQuery;

public interface AdministrationPort {
  AccountPageResult search(SearchAccountsQuery query);

  AccountResult changeStatus(ChangeAccountStatusCommand command);

  AccountResult changeRole(ChangeAccountRoleCommand command);

  /** Cập nhật bản sao cấp bậc từ token của người vừa đăng nhập. */
  void recordRoleLevel(UUID userId, Set<String> roles);
}
