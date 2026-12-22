package vt.voyager.user_service.domain.port;

import java.util.Optional;
import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

/** Keycloak là nguồn chính của role và trạng thái khoá (ADR-004). */
public interface AccountAdminPort {
  /** Rỗng nếu không có tài khoản. */
  Optional<RoleLevel> roleLevel(UserId userId);

  /** Khoá còn huỷ mọi phiên đang mở. */
  void setLocked(UserId userId, boolean locked);

  void grantRole(UserId userId, RoleLevel role);

  void revokeRole(UserId userId, RoleLevel role);
}
