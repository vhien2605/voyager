package vt.voyager.user_service.domain.value;

import java.util.Collection;
import java.util.List;

/** Thứ tự khai báo là thứ tự cấp bậc (R3). */
public enum RoleLevel {
  USER,
  MODERATOR,
  ADMIN,
  SUPER_ADMIN;

  public static RoleLevel highestOf(Collection<String> roles) {
    RoleLevel highest = USER;
    for (RoleLevel level : values()) {
      if (roles.contains(level.name())) {
        highest = level;
      }
    }
    return highest;
  }

  public boolean isAdministrator() {
    return compareTo(ADMIN) >= 0;
  }

  /** Cấp được thấy khi tìm kiếm: ADMIN chỉ thấy cấp thấp hơn, SUPER_ADMIN thấy tất cả. */
  public List<RoleLevel> visibleLevels() {
    if (!isAdministrator()) {
      return List.of();
    }
    return List.of(values()).stream()
        .filter(level -> this == SUPER_ADMIN || level.compareTo(this) < 0)
        .toList();
  }

  /** R7: chỉ quản lý tài khoản thấp hơn mình. */
  public boolean canManage(RoleLevel target) {
    return isAdministrator() && target.compareTo(this) < 0;
  }

  /** R4, R5, R7, R8: chỉ cấp hoặc thu hồi role thấp hơn mình, không bao giờ SUPER_ADMIN. */
  public boolean canAssign(RoleLevel role) {
    return isAdministrator() && role != SUPER_ADMIN && role.compareTo(this) < 0;
  }
}
