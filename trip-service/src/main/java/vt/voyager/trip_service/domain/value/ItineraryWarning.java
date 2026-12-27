package vt.voyager.trip_service.domain.value;

/**
 * Cảnh báo không chặn lưu (RULE-11): {@code OVERLAP}, {@code TRAVEL_TIME} (kèm {@code
 * requiredMinutes}), {@code MAYBE_CLOSED} (kèm {@code openingToday}).
 */
public record ItineraryWarning(String code, Integer requiredMinutes, String openingToday) {
  public static final String OVERLAP = "OVERLAP";
  public static final String TRAVEL_TIME = "TRAVEL_TIME";
  public static final String MAYBE_CLOSED = "MAYBE_CLOSED";

  public static ItineraryWarning overlap() {
    return new ItineraryWarning(OVERLAP, null, null);
  }

  public static ItineraryWarning travelTime(int requiredMinutes) {
    return new ItineraryWarning(TRAVEL_TIME, requiredMinutes, null);
  }

  public static ItineraryWarning maybeClosed(String openingToday) {
    return new ItineraryWarning(MAYBE_CLOSED, null, openingToday);
  }
}
