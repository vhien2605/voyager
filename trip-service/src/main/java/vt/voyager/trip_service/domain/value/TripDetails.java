package vt.voyager.trip_service.domain.value;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/**
 * Thông tin của một Trip, đã kiểm theo RULE-16, RULE-18, RULE-24. Value object: không đổi, tạo
 * bằng {@link #of} và kiểm ngay khi tạo.
 */
public record TripDetails(
    String name,
    String description,
    LocalDate startDate,
    LocalDate endDate,
    int travelers,
    Long budgetVnd,
    Set<TripGoal> goals,
    String goalNote) {
  public static final int MAX_DAYS = 30;
  public static final int MAX_NAME = 120;
  public static final String COPY_SUFFIX = " (bản sao)";
  public static final long MAX_BUDGET = 100_000_000_000L;

  public TripDetails {
    goals = Set.copyOf(goals);
  }

  /** Kiểm và chuẩn hoá; gom mọi lỗi rồi ném một {@link InvalidInputException}. */
  public static TripDetails of(
      String name,
      String description,
      LocalDate startDate,
      LocalDate endDate,
      Integer travelers,
      Long budgetVnd,
      List<String> goals,
      String goalNote) {
    var errors = new ArrayList<FieldError>();
    String cleanName = UserText.required("name", name, MAX_NAME, errors);
    String cleanDescription = UserText.optional("description", description, 2000, true, errors);
    String cleanGoalNote = UserText.optional("goalNote", goalNote, 500, true, errors);
    if ((startDate == null) != (endDate == null)) {
      errors.add(new FieldError("endDate", "REQUIRED_TOGETHER"));
    } else if (startDate != null) {
      if (endDate.isBefore(startDate)) {
        errors.add(new FieldError("endDate", "BEFORE_START"));
      } else if (ChronoUnit.DAYS.between(startDate, endDate) + 1 > MAX_DAYS) {
        errors.add(new FieldError("endDate", "TOO_LONG"));
      }
    }
    int people = travelers == null ? 1 : travelers;
    if (people < 1 || people > 50) {
      errors.add(new FieldError("travelers", "RANGE"));
    }
    if (budgetVnd != null && (budgetVnd < 0 || budgetVnd > MAX_BUDGET)) {
      errors.add(new FieldError("budgetVnd", "RANGE"));
    }
    var parsedGoals = EnumSet.noneOf(TripGoal.class);
    for (String goal : goals == null ? List.<String>of() : goals) {
      try {
        parsedGoals.add(TripGoal.valueOf(goal));
      } catch (IllegalArgumentException | NullPointerException e) {
        errors.add(new FieldError("goals", "UNKNOWN"));
        break;
      }
    }
    if (!errors.isEmpty()) {
      throw new InvalidInputException(errors);
    }
    return new TripDetails(
        cleanName, cleanDescription, startDate, endDate, people, budgetVnd, parsedGoals, cleanGoalNote);
  }

  /** Số ngày của lịch trình; 0 khi chưa có ngày. */
  /**
   * FR-017: thông tin của bản sao. Tên thêm " (bản sao)"; quá 120 ký tự thì cắt phần tên gốc, để
   * hậu tố luôn còn nguyên.
   */
  public TripDetails asCopy() {
    int keep = MAX_NAME - COPY_SUFFIX.length();
    String base =
        name.codePointCount(0, name.length()) > keep
            ? name.substring(0, name.offsetByCodePoints(0, keep))
            : name;
    return new TripDetails(
        base + COPY_SUFFIX,
        description,
        startDate,
        endDate,
        travelers,
        budgetVnd,
        goals,
        goalNote);
  }

  public int dayCount() {
    return startDate == null ? 0 : (int) ChronoUnit.DAYS.between(startDate, endDate) + 1;
  }

  public boolean hasDates() {
    return startDate != null;
  }

  /** Ngày thứ {@code index} (từ 1). */
  public LocalDate dateOf(int index) {
    if (index < 1 || index > dayCount()) {
      throw new IllegalArgumentException("Ngày " + index + " ngoài chuyến đi");
    }
    return startDate.plusDays(index - 1L);
  }
}
