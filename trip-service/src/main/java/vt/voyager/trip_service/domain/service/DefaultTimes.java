package vt.voyager.trip_service.domain.service;

import java.time.LocalTime;
import java.util.Optional;
import vt.voyager.trip_service.domain.value.TimeSlot;

/**
 * RULE-20: bắt đầu sau Activity có giờ kết thúc muộn nhất của ngày cộng thời gian di chuyển, làm
 * tròn lên 5 phút, hoặc 08:00 nếu ngày chưa có Activity có giờ; thời lượng là thời lượng gợi ý của
 * Place hoặc 60 phút; kết thúc quá 23:59 thì không gán giờ.
 */
public final class DefaultTimes {
  private static final int LAST_MINUTE = 23 * 60 + 59;
  private static final int FIRST_START = 8 * 60;

  private DefaultTimes() {}

  public static Optional<TimeSlot> next(
      LocalTime lastEnd, int travelMinutes, Integer suggestedMinutes) {
    int start =
        lastEnd == null
            ? FIRST_START
            : roundUpToFive(lastEnd.toSecondOfDay() / 60 + travelMinutes);
    int end = start + (suggestedMinutes == null ? 60 : suggestedMinutes);
    if (end > LAST_MINUTE) {
      return Optional.empty();
    }
    return Optional.of(new TimeSlot(LocalTime.of(start / 60, start % 60), LocalTime.of(end / 60, end % 60)));
  }

  private static int roundUpToFive(int minutes) {
    return (minutes + 4) / 5 * 5;
  }
}
