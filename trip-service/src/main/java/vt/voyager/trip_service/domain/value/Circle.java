package vt.voyager.trip_service.domain.value;

import java.util.Set;
import java.util.UUID;

/** Quan hệ xã hội của một User do user-service giữ (ADR-034): bạn bè và người có Block. */
public record Circle(Set<UUID> friendIds, Set<UUID> blockedIds) {
  public Circle {
    friendIds = Set.copyOf(friendIds);
    blockedIds = Set.copyOf(blockedIds);
  }

  /** RULE-14, RULE-15: chỉ mời bạn bè, không mời người có Block (theo cả hai chiều). */
  public boolean invitable(UUID user) {
    return friendIds.contains(user) && !blockedIds.contains(user);
  }
}
