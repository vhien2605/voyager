package vt.voyager.user_service.domain.value;

/** Ai xem được hồ sơ đầy đủ. */
public enum ProfileVisibility {
  MEMBERS,
  FRIENDS,
  ONLY_ME;

  public boolean opensTo(Relationship relationship) {
    return relationship == Relationship.SELF
        || this == MEMBERS
        || (this == FRIENDS && relationship == Relationship.FRIENDS);
  }

  public boolean followableBy(boolean friend) {
    return this == MEMBERS || (this == FRIENDS && friend);
  }
}
