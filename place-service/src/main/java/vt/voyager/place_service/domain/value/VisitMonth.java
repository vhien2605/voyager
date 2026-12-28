package vt.voyager.place_service.domain.value;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.regex.Pattern;
import vt.voyager.place_service.domain.exception.InvalidReviewException;

/** Tháng đi. Giới hạn D7 chỉ xét lúc người viết nhập, không xét lại khi đọc từ database. */
public record VisitMonth(YearMonth value) {
  private static final Pattern FORMAT = Pattern.compile("\\d{4}-(0[1-9]|1[0-2])");
  private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

  /** "YYYY-MM" từ 10 năm trước tới tháng này theo giờ Việt Nam; bỏ trống được. */
  public static VisitMonth parse(String raw, Instant now) {
    if (raw == null) {
      return null;
    }
    var current = YearMonth.from(now.atZone(VIETNAM));
    if (FORMAT.matcher(raw).matches()) {
      var month = YearMonth.parse(raw);
      if (!month.isAfter(current) && !month.isBefore(current.minusYears(10))) {
        return new VisitMonth(month);
      }
    }
    throw new InvalidReviewException("visitedMonth", "Tháng đi nằm trong 10 năm qua, không ở tương lai");
  }
}
