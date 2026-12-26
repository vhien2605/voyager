package vt.voyager.user_service.application.port.outbound;

import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.application.dto.AccountPage;
import vt.voyager.user_service.application.dto.AccountSummary;
import vt.voyager.user_service.domain.criteria.AccountCriteria;
import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

/** Bản sao cấp và trạng thái khoá để tìm và lọc; không dùng để phân quyền. */
public interface AccountDirectoryPort {
  AccountPage search(AccountCriteria criteria);

  Optional<AccountSummary> findById(UserId userId);

  /** Mọi tài khoản đang bị khoá. */
  List<UserId> lockedIds();

  // Hai lần ghi dưới là một câu SQL, không qua aggregate: đây là bản sao dữ liệu Keycloak sở hữu.
  // Không đọc rồi ghi nên không lost update; bản sao chỉ để tìm và lọc, không để phân quyền.
  void recordRoleLevel(UserId userId, RoleLevel level);

  void recordLocked(UserId userId, boolean locked);
}
