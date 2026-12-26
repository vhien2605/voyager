package vt.voyager.place_service.domain.value;

import java.util.List;

/** Giờ mở cửa của một ngày; danh sách rỗng là ngày nghỉ. */
public record DayHours(int dayOfWeek, List<OpeningPeriod> periods) {
  public DayHours {
    periods = List.copyOf(periods);
  }
}
