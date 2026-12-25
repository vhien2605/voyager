package vt.voyager.place_service.domain.value;

import java.time.LocalTime;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/**
 * Một khoảng mở cửa trong ngày theo giờ Asia/Ho_Chi_Minh. Giờ đóng nhỏ hơn giờ mở nghĩa là khoảng
 * qua nửa đêm, kéo sang ngày sau (RULE-18).
 */
public record OpeningPeriod(int dayOfWeek, LocalTime opens, LocalTime closes, boolean allDay) {

  public OpeningPeriod {
    boolean shapeOk =
        allDay
            ? opens == null && closes == null
            : opens != null && closes != null && !opens.equals(closes);
    if (dayOfWeek < 1 || dayOfWeek > 7 || !shapeOk) {
      throw new InvalidPlaceInputException("INVALID_OPENING_PERIOD", "Khoảng giờ mở cửa không hợp lệ");
    }
  }

  public static OpeningPeriod allDay(int dayOfWeek) {
    return new OpeningPeriod(dayOfWeek, null, null, true);
  }

  public static OpeningPeriod of(int dayOfWeek, String opens, String closes) {
    return new OpeningPeriod(dayOfWeek, LocalTime.parse(opens), LocalTime.parse(closes), false);
  }
}
