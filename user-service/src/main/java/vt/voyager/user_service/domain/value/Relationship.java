package vt.voyager.user_service.domain.value;

/** Quan hệ của người xem với một User khác. */
public enum Relationship {
  SELF,
  NONE,
  OUTGOING,
  INCOMING,
  FRIENDS
}
