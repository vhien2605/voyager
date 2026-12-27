package vt.voyager.trip_service.domain.aggregate;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.trip_service.domain.exception.ActivityNotFoundException;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.FieldError;
import vt.voyager.trip_service.domain.value.ItinerarySnapshot;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;
import vt.voyager.trip_service.domain.value.TimeSlot;

/**
 * Aggregate root của lịch trình hiện hành của một Trip (ADR-027). Invariant: tối đa 300 Activity;
 * {@code position} trong mỗi nhóm (một ngày hoặc Unscheduled) liên tục từ 0; Activity Unscheduled
 * không có giờ; giờ cùng có hoặc cùng vắng và kết thúc sau bắt đầu (RULE-10).
 */
public final class Itinerary {
  public static final int MAX_ACTIVITIES = 300;

  private final UUID tripId;
  private final List<Activity> activities;

  private Itinerary(UUID tripId, List<Activity> activities) {
    this.tripId = tripId;
    this.activities = new ArrayList<>(activities);
  }

  public static Itinerary restore(UUID tripId, List<Activity> activities) {
    return new Itinerary(tripId, activities);
  }

  /** RULE-10: lỗi thêm vào {@code errors}; không ném. */
  public static void checkTimes(
      Integer dayIndex, LocalTime start, LocalTime end, List<FieldError> errors) {
    if ((start == null) != (end == null)) {
      errors.add(new FieldError("endTime", "REQUIRED_TOGETHER"));
    } else if (start != null && !end.isAfter(start)) {
      errors.add(new FieldError("endTime", "NOT_AFTER_START"));
    } else if (start != null && dayIndex == null) {
      errors.add(new FieldError("startTime", "REQUIRES_DAY"));
    }
  }

  private static void requireTimes(Integer dayIndex, LocalTime start, LocalTime end) {
    var errors = new ArrayList<FieldError>();
    checkTimes(dayIndex, start, end, errors);
    if (!errors.isEmpty()) {
      throw new InvalidInputException(errors);
    }
  }

  private static void requireDay(Integer dayIndex, int dayCount) {
    if (dayIndex != null && (dayIndex < 1 || dayIndex > dayCount)) {
      throw RuleViolationException.unprocessable("DAY_OUT_OF_RANGE");
    }
  }

  /** Thêm vào cuối nhóm (FR-009). Giờ mặc định do nơi gọi tính trước (RULE-20). */
  public Activity add(
      UUID id,
      ActivityKind kind,
      String title,
      PlaceSnapshot place,
      Integer dayIndex,
      LocalTime start,
      LocalTime end,
      String note,
      int dayCount) {
    requireDay(dayIndex, dayCount);
    requireTimes(dayIndex, start, end);
    if (activities.size() >= MAX_ACTIVITIES) {
      throw RuleViolationException.unprocessable("LIMIT_EXCEEDED");
    }
    var activity =
        Activity.restore(id, kind, title, place, dayIndex, group(dayIndex).size(), start, end, note);
    activities.add(activity);
    return activity;
  }

  public Activity find(UUID id) {
    return activities.stream()
        .filter(a -> a.id().equals(id))
        .findFirst()
        .orElseThrow(ActivityNotFoundException::new);
  }

  /** Đặt hoặc bỏ giờ (cả hai null). */
  public void retime(UUID id, LocalTime start, LocalTime end) {
    var activity = find(id);
    requireTimes(activity.dayIndex(), start, end);
    activity.times(start, end);
  }

  /** Tiêu đề chỉ sửa được ở việc tự do. */
  public void rename(UUID id, String title) {
    var activity = find(id);
    if (activity.kind() != ActivityKind.CUSTOM) {
      throw new InvalidInputException("title", "PLACE_ACTIVITY");
    }
    activity.rename(title);
  }

  public void annotate(UUID id, String note) {
    find(id).annotate(note);
  }

  /**
   * FR-010: rút khỏi nhóm cũ, chèn vào nhóm {@code dayIndex} tại {@code position} (vắng hoặc quá
   * cỡ thì cuối nhóm). Vào Unscheduled thì bỏ giờ; từ Unscheduled vào ngày thì nhận {@code
   * defaults} (có thể null); đổi ngày thì giữ giờ.
   */
  public void move(UUID id, Integer dayIndex, Integer position, int dayCount, TimeSlot defaults) {
    var activity = find(id);
    requireDay(dayIndex, dayCount);
    if (position != null && position < 0) {
      throw new InvalidInputException("position", "RANGE");
    }
    Integer from = activity.dayIndex();
    var source = group(from);
    source.remove(activity);
    renumber(source);
    var target = Objects.equals(from, dayIndex) ? source : group(dayIndex);
    int at = position == null ? target.size() : Math.min(position, target.size());
    target.add(at, activity);
    activity.placeAt(dayIndex, at);
    renumber(target);
    if (dayIndex == null) {
      activity.times(null, null);
    } else if (from == null) {
      activity.times(
          defaults == null ? null : defaults.start(), defaults == null ? null : defaults.end());
    }
  }

  public Activity remove(UUID id) {
    var activity = find(id);
    activities.remove(activity);
    renumber(group(activity.dayIndex()));
    return activity;
  }

  /**
   * FR-004, RULE-09: Trip còn {@code dayCount} ngày; Activity ở ngày sau đó vào cuối Unscheduled
   * theo (ngày, position), bỏ giờ. Trả số Activity đã dời.
   */
  public int shrinkTo(int dayCount) {
    var moving =
        activities.stream()
            .filter(a -> a.dayIndex() != null && a.dayIndex() > dayCount)
            .sorted(Comparator.comparing(Activity::dayIndex).thenComparing(Activity::position))
            .toList();
    int next = group(null).size();
    for (Activity a : moving) {
      a.placeAt(null, next++);
      a.times(null, null);
    }
    return moving.size();
  }

  /** FR-014: bản chụp định dạng hiện hành; các ngày theo thứ tự, Unscheduled sau cùng. */
  public ItinerarySnapshot snapshot(List<DestinationRef> destinations) {
    var entries =
        activities.stream()
            .sorted(
                Comparator.comparing(
                        Activity::dayIndex, Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
                    .thenComparingInt(Activity::position))
            .map(
                a ->
                    new ItinerarySnapshot.Entry(
                        a.kind(),
                        a.title(),
                        a.place(),
                        a.dayIndex(),
                        a.position(),
                        a.startTime(),
                        a.endTime(),
                        a.note()))
            .toList();
    return new ItinerarySnapshot(ItinerarySnapshot.SCHEMA_VERSION, destinations, entries);
  }

  /**
   * FR-014, RULE-13: thay mọi Activity bằng nội dung bản chụp, với id mới và Place Snapshot cũ.
   * Activity ở ngày sau {@code dayCount} vào cuối Unscheduled theo (ngày, position), bỏ giờ.
   */
  public void restoreFrom(ItinerarySnapshot snapshot, int dayCount) {
    snapshot.requireSupported();
    activities.clear();
    var ordered =
        snapshot.activities().stream()
            .sorted(
                Comparator.comparing(
                        ItinerarySnapshot.Entry::dayIndex,
                        Comparator.nullsFirst(Comparator.<Integer>naturalOrder()))
                    .thenComparingInt(ItinerarySnapshot.Entry::position))
            .toList();
    for (var e : ordered) {
      Integer day = e.dayIndex() != null && e.dayIndex() <= dayCount ? e.dayIndex() : null;
      activities.add(
          Activity.restore(
              UUID.randomUUID(),
              e.kind(),
              e.title(),
              e.place(),
              day,
              group(day).size(),
              day == null ? null : e.startTime(),
              day == null ? null : e.endTime(),
              e.note()));
    }
  }

  /** Activity có giờ kết thúc muộn nhất trong ngày (RULE-20). */
  public Optional<Activity> lastTimed(int dayIndex) {
    return group(dayIndex).stream()
        .filter(Activity::timed)
        .max(Comparator.comparing(Activity::endTime));
  }

  /** Một nhóm theo {@code position}; {@code null} là Unscheduled. Danh sách mới, sửa không ảnh hưởng. */
  public List<Activity> group(Integer dayIndex) {
    return new ArrayList<>(
        activities.stream()
            .filter(a -> Objects.equals(a.dayIndex(), dayIndex))
            .sorted(Comparator.comparingInt(Activity::position))
            .toList());
  }

  private static void renumber(List<Activity> group) {
    for (int i = 0; i < group.size(); i++) {
      group.get(i).placeAt(group.get(i).dayIndex(), i);
    }
  }

  public UUID tripId() {
    return tripId;
  }

  public List<Activity> activities() {
    return List.copyOf(activities);
  }

  public int size() {
    return activities.size();
  }
}
