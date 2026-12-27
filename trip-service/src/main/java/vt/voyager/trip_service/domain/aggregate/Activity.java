package vt.voyager.trip_service.domain.aggregate;

import java.time.LocalTime;
import java.util.UUID;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * Entity trong aggregate {@link Itinerary}: một việc của lịch trình. {@code dayIndex} null là
 * Unscheduled. Chỉ {@link Itinerary} đổi được vị trí và giờ (cửa duy nhất của aggregate).
 */
public final class Activity {
  private final UUID id;
  private final ActivityKind kind;
  private String title;
  private PlaceSnapshot place;
  private Integer dayIndex;
  private int position;
  private LocalTime startTime;
  private LocalTime endTime;
  private String note;

  private Activity(
      UUID id,
      ActivityKind kind,
      String title,
      PlaceSnapshot place,
      Integer dayIndex,
      int position,
      LocalTime startTime,
      LocalTime endTime,
      String note) {
    this.id = id;
    this.kind = kind;
    this.title = title;
    this.place = place;
    this.dayIndex = dayIndex;
    this.position = position;
    this.startTime = startTime;
    this.endTime = endTime;
    this.note = note;
  }

  public static Activity restore(
      UUID id,
      ActivityKind kind,
      String title,
      PlaceSnapshot place,
      Integer dayIndex,
      int position,
      LocalTime startTime,
      LocalTime endTime,
      String note) {
    return new Activity(id, kind, title, place, dayIndex, position, startTime, endTime, note);
  }

  /** Tên hiển thị: tên Place, hoặc tiêu đề của việc tự do. */
  public String displayTitle() {
    return kind == ActivityKind.PLACE ? place.name() : title;
  }

  public boolean timed() {
    return startTime != null;
  }

  void placeAt(Integer day, int newPosition) {
    this.dayIndex = day;
    this.position = newPosition;
  }

  void times(LocalTime start, LocalTime end) {
    this.startTime = start;
    this.endTime = end;
  }

  void rename(String newTitle) {
    this.title = newTitle;
  }

  void annotate(String newNote) {
    this.note = newNote;
  }

  void refresh(PlaceSnapshot snapshot) {
    this.place = snapshot;
  }

  public UUID id() {
    return id;
  }

  public ActivityKind kind() {
    return kind;
  }

  public String title() {
    return title;
  }

  public PlaceSnapshot place() {
    return place;
  }

  public Integer dayIndex() {
    return dayIndex;
  }

  public int position() {
    return position;
  }

  public LocalTime startTime() {
    return startTime;
  }

  public LocalTime endTime() {
    return endTime;
  }

  public String note() {
    return note;
  }
}
