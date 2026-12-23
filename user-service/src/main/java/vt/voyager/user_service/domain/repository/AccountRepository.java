package vt.voyager.user_service.domain.repository;

import java.util.Optional;
import vt.voyager.user_service.domain.criteria.AccountCriteria;
import vt.voyager.user_service.domain.value.AccountPage;
import vt.voyager.user_service.domain.value.AccountSummary;
import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

/** Bản sao cấp và trạng thái khoá để tìm và lọc; không dùng để phân quyền. */
public interface AccountRepository {
  AccountPage search(AccountCriteria criteria);

  Optional<AccountSummary> findById(UserId userId);

  void recordRoleLevel(UserId userId, RoleLevel level);

  void recordLocked(UserId userId, boolean locked);
}
