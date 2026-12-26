package vt.voyager.community_service.domain.value;

import java.util.Set;

/** Quan hệ của một người: bạn bè, đang theo dõi, và đang chặn nhau (cả hai chiều). */
public record Circle(Set<UserId> friends, Set<UserId> following, Set<UserId> blocked) {
  public static final Circle EMPTY = new Circle(Set.of(), Set.of(), Set.of());
}
