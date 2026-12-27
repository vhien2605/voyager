package vt.voyager.trip_service.domain.value;

import java.time.LocalTime;
import java.util.ArrayList;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/**
 * Sửa một Activity (FR-009, FR-010). Chỉ trường có mặt được đổi: {@code dayGiven} là có khoá
 * {@code dayIndex} (null là Unscheduled); {@code retime} là có giờ mới hoặc {@code clearTime}.
 */
public record ActivityPatch(
    boolean dayGiven,
    Integer dayIndex,
    Integer position,
    boolean retime,
    LocalTime startTime,
    LocalTime endTime,
    boolean noteGiven,
    String note,
    boolean titleGiven,
    String title) {

  public static ActivityPatch of(
      boolean dayGiven,
      Integer dayIndex,
      Integer position,
      LocalTime start,
      LocalTime end,
      boolean clearTime,
      boolean noteGiven,
      String note,
      boolean titleGiven,
      String title) {
    var errors = new ArrayList<FieldError>();
    if (clearTime && (start != null || end != null)) {
      errors.add(new FieldError("clearTime", "CONFLICT"));
    } else if ((start == null) != (end == null)) {
      errors.add(new FieldError("endTime", "REQUIRED_TOGETHER"));
    } else if (start != null && !end.isAfter(start)) {
      errors.add(new FieldError("endTime", "NOT_AFTER_START"));
    }
    String cleanTitle =
        titleGiven ? UserText.required("title", title, ActivityInput.MAX_TITLE, errors) : null;
    String cleanNote =
        noteGiven ? UserText.optional("note", note, ActivityInput.MAX_NOTE, true, errors) : null;
    if (!errors.isEmpty()) {
      throw new InvalidInputException(errors);
    }
    return new ActivityPatch(
        dayGiven,
        dayIndex,
        position,
        clearTime || start != null,
        start,
        end,
        noteGiven,
        cleanNote,
        titleGiven,
        cleanTitle);
  }

  /** Đổi chỗ khi có ngày đích hoặc vị trí mới. */
  public boolean moves() {
    return dayGiven || position != null;
  }
}
