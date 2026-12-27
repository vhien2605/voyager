package vt.voyager.trip_service.domain.value;

/** Ma trận quyền RULE-02 (ADR-033). Hàm thuần. */
public final class TripPolicy {
  private TripPolicy() {}

  public static boolean allows(TripRole role, TripAction action) {
    return switch (action) {
      case VIEW, COPY -> true;
      case EDIT -> role != TripRole.VIEWER;
      case MANAGE_MEMBERS, CHANGE_STATUS, DELETE -> role == TripRole.OWNER;
      case LEAVE -> role != TripRole.OWNER;
    };
  }
}
