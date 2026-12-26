package vt.voyager.place_service.domain.value;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Tên category Commons đã chuẩn hoá (RULE-20): bỏ tiền tố {@code Category:} (không phân biệt hoa
 * thường), giải mã URL, {@code _} thành khoảng trắng, 1–240 ký tự, không chứa {@code |#<>[]{}} hay
 * ký tự điều khiển. {@code title} không có tiền tố.
 */
public record CommonsCategoryName(String title) {
  static final int MAX_LENGTH = 240;
  private static final Pattern FORBIDDEN = Pattern.compile("[|#<>\\[\\]{}\\p{Cntrl}]");
  private static final Pattern PREFIX = Pattern.compile("(?i)^category:");

  public static Optional<CommonsCategoryName> parse(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String value;
    try {
      value = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    value = PREFIX.matcher(value.replace('_', ' ').strip()).replaceFirst("").strip();
    if (value.isEmpty() || value.length() > MAX_LENGTH || FORBIDDEN.matcher(value).find()) {
      return Optional.empty();
    }
    return Optional.of(new CommonsCategoryName(value));
  }

  /** Chỉ {@code wikimedia_commons=Category:…}; tên file hay giá trị khác không phải category. */
  public static Optional<CommonsCategoryName> fromOsmTags(Map<String, String> tags) {
    String value = tags.get("wikimedia_commons");
    if (value == null || !PREFIX.matcher(value.strip()).find()) {
      return Optional.empty();
    }
    return parse(value);
  }

  public String pageTitle() {
    return "Category:" + title;
  }
}
