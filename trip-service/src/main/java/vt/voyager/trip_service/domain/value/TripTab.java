package vt.voyager.trip_service.domain.value;

import java.util.EnumSet;
import java.util.Set;

/** Tab của trang danh sách (RULE-23). */
public enum TripTab {
  ALL(EnumSet.allOf(TripStatus.class)),
  PLANNING(EnumSet.of(TripStatus.DRAFT, TripStatus.PLANNING)),
  CONFIRMED(EnumSet.of(TripStatus.CONFIRMED, TripStatus.IN_PROGRESS)),
  HISTORY(EnumSet.of(TripStatus.COMPLETED)),
  CANCELLED(EnumSet.of(TripStatus.CANCELLED));

  private final Set<TripStatus> statuses;

  TripTab(Set<TripStatus> statuses) {
    this.statuses = statuses;
  }

  public Set<TripStatus> statuses() {
    return Set.copyOf(statuses);
  }
}
