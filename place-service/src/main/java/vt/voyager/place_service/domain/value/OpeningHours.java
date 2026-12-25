package vt.voyager.place_service.domain.value;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Mọi khoảng mở cửa của một Place. Rỗng nghĩa là chưa có thông tin, không phải đóng cửa. */
public record OpeningHours(List<OpeningPeriod> periods) {

  private static final Comparator<OpeningPeriod> ORDER =
      Comparator.comparing((OpeningPeriod p) -> !p.allDay())
          .thenComparing(OpeningPeriod::opens, Comparator.nullsFirst(Comparator.naturalOrder()));

  public OpeningHours {
    periods = List.copyOf(periods);
  }

  public boolean known() {
    return !periods.isEmpty();
  }

  /** Đủ 7 ngày từ thứ Hai (1) tới Chủ nhật (7) khi đã biết giờ; rỗng khi chưa biết. */
  public List<DayHours> weekView() {
    if (!known()) {
      return List.of();
    }
    return IntStream.rangeClosed(1, 7)
        .mapToObj(
            day ->
                new DayHours(
                    day,
                    periods.stream().filter(p -> p.dayOfWeek() == day).sorted(ORDER).toList()))
        .toList();
  }
}
