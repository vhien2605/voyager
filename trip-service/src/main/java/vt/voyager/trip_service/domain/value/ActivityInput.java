package vt.voyager.trip_service.domain.value;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Itinerary;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/**
 * Activity mới (FR-009): đúng một trong {@code placeId} (Place Activity) và {@code title} (việc tự
 * do); {@code dayIndex} null là Unscheduled; giờ cùng có hoặc cùng vắng (RULE-10).
 */
public record ActivityInput(
    UUID placeId, String title, Integer dayIndex, LocalTime startTime, LocalTime endTime, String note) {
  public static final int MAX_TITLE = 120;
  public static final int MAX_NOTE = 500;

  /** Trim chữ và kiểm mọi trường; lỗi gom vào một 400. */
  public static ActivityInput of(
      UUID placeId, String title, Integer dayIndex, LocalTime start, LocalTime end, String note) {
    var errors = new ArrayList<FieldError>();
    String cleanTitle = null;
    boolean hasTitle = title != null && !title.isBlank();
    if ((placeId == null) == !hasTitle) {
      errors.add(new FieldError("placeId", "EXACTLY_ONE"));
    } else if (hasTitle) {
      cleanTitle = UserText.required("title", title, MAX_TITLE, errors);
    }
    String cleanNote = UserText.optional("note", note, MAX_NOTE, true, errors);
    Itinerary.checkTimes(dayIndex, start, end, errors);
    if (!errors.isEmpty()) {
      throw new InvalidInputException(errors);
    }
    return new ActivityInput(placeId, cleanTitle, dayIndex, start, end, cleanNote);
  }

  public boolean timed() {
    return startTime != null;
  }
}
