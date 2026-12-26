package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

public enum PostVisibility {
  PUBLIC,
  FRIENDS,
  ONLY_ME;

  public boolean narrowerThan(PostVisibility other) {
    return compareTo(other) > 0;
  }

  public static PostVisibility of(String name) {
    for (var it : values()) {
      if (it.name().equals(name)) {
        return it;
      }
    }
    throw new InvalidFieldException("visibility");
  }
}
