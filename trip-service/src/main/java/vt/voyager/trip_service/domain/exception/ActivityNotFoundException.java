package vt.voyager.trip_service.domain.exception;

/** Activity không thuộc lịch trình của Trip (404 {@code ACTIVITY_NOT_FOUND}). */
public class ActivityNotFoundException extends NotFoundException {
  public ActivityNotFoundException() {
    super("ACTIVITY_NOT_FOUND");
  }
}
