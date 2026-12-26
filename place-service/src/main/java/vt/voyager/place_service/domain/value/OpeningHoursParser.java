package vt.voyager.place_service.domain.value;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Phân tích phần con đơn giản của cú pháp {@code opening_hours} (ADR-017, RULE-06): {@code 24/7},
 * hoặc các luật cách nhau bằng {@code ;}, mỗi luật là danh sách ngày (có thể vắng) rồi danh sách
 * khoảng giờ hoặc {@code off}. Luật sau thay thế các ngày nó nêu. Có bất kỳ token nào khác thì cả
 * chuỗi không phân tích được và kết quả là rỗng ("chưa có thông tin"), không bao giờ suy đoán.
 */
public final class OpeningHoursParser {
  private static final List<String> DAYS = List.of("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su");
  private static final Pattern DAY_SPEC =
      Pattern.compile("(Mo|Tu|We|Th|Fr|Sa|Su)(-(Mo|Tu|We|Th|Fr|Sa|Su))?(,(Mo|Tu|We|Th|Fr|Sa|Su)(-(Mo|Tu|We|Th|Fr|Sa|Su))?)*");
  private static final Pattern RANGE = Pattern.compile("([01]\\d|2[0-3]):([0-5]\\d)-([01]\\d|2[0-4]):([0-5]\\d)");

  private OpeningHoursParser() {}

  public static Optional<OpeningHours> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    String text = raw.strip();
    if (text.equals("24/7")) {
      var periods = new ArrayList<OpeningPeriod>();
      for (int day = 1; day <= 7; day++) {
        periods.add(OpeningPeriod.allDay(day));
      }
      return Optional.of(new OpeningHours(periods));
    }
    // Ngày (1..7) → khoảng giờ; luật sau thay thế ngày nó nêu.
    Map<Integer, List<OpeningPeriod>> week = new LinkedHashMap<>();
    for (String rawRule : text.split(";", -1)) {
      String rule = rawRule.strip();
      if (rule.isEmpty()) {
        return Optional.empty();
      }
      String[] parts = rule.split("\\s+");
      List<Integer> days;
      String times;
      if (parts.length == 2 && DAY_SPEC.matcher(parts[0]).matches()) {
        days = days(parts[0]);
        times = parts[1];
      } else if (parts.length == 1) {
        days = List.of(1, 2, 3, 4, 5, 6, 7);
        times = parts[0];
      } else {
        return Optional.empty();
      }
      List<OpeningPeriod> template;
      if (times.equals("off")) {
        template = List.of();
      } else {
        template = new ArrayList<>();
        for (String range : times.split(",")) {
          var m = RANGE.matcher(range);
          if (!m.matches()) {
            return Optional.empty();
          }
          int closeHour = Integer.parseInt(m.group(3));
          int closeMinute = Integer.parseInt(m.group(4));
          if (closeHour == 24 && closeMinute != 0) {
            return Optional.empty();
          }
          LocalTime opens = LocalTime.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
          // 24:00 là hết ngày: lưu thành 00:00, tức khoảng qua nửa đêm (EC-007).
          LocalTime closes = closeHour == 24 ? LocalTime.MIDNIGHT : LocalTime.of(closeHour, closeMinute);
          if (opens.equals(closes)) {
            return Optional.empty();
          }
          template.add(new OpeningPeriod(1, opens, closes, false));
        }
      }
      for (int day : days) {
        var periods = new ArrayList<OpeningPeriod>();
        for (OpeningPeriod p : template) {
          periods.add(new OpeningPeriod(day, p.opens(), p.closes(), false));
        }
        week.put(day, periods);
      }
    }
    var all = new ArrayList<OpeningPeriod>();
    week.values().forEach(all::addAll);
    return Optional.of(new OpeningHours(all));
  }

  private static List<Integer> days(String spec) {
    var result = new ArrayList<Integer>();
    for (String item : spec.split(",")) {
      String[] range = item.split("-");
      int from = DAYS.indexOf(range[0]) + 1;
      int to = range.length == 2 ? DAYS.indexOf(range[1]) + 1 : from;
      // Mo-Su là cả tuần; Sa-Mo (vòng qua cuối tuần) cũng hợp lệ trong OSM.
      for (int day = from; ; day = day % 7 + 1) {
        if (!result.contains(day)) {
          result.add(day);
        }
        if (day == to) {
          break;
        }
      }
    }
    return result;
  }
}
