package vt.voyager.trip_service.domain.value;

import java.util.List;

/** RULE-24: chữ người dùng nhập được trim; ký tự điều khiển bị từ chối. */
public final class UserText {
  private UserText() {}

  /**
   * Trim và kiểm một trường tuỳ chọn. Rỗng sau khi trim thì trả {@code null}. Lỗi được thêm vào
   * {@code errors}.
   */
  public static String optional(
      String field, String value, int max, boolean multiline, List<FieldError> errors) {
    if (value == null) {
      return null;
    }
    String trimmed = value.strip();
    if (trimmed.isEmpty()) {
      return null;
    }
    return check(field, trimmed, max, multiline, errors);
  }

  /** Trường bắt buộc, độ dài 1…{@code max} sau khi trim. */
  public static String required(String field, String value, int max, List<FieldError> errors) {
    String trimmed = value == null ? "" : value.strip();
    if (trimmed.isEmpty()) {
      errors.add(new FieldError(field, "SIZE"));
      return trimmed;
    }
    return check(field, trimmed, max, false, errors);
  }

  private static String check(
      String field, String value, int max, boolean multiline, List<FieldError> errors) {
    if (hasControl(value, multiline)) {
      errors.add(new FieldError(field, "CONTROL_CHAR"));
    } else if (value.codePointCount(0, value.length()) > max) {
      errors.add(new FieldError(field, "SIZE"));
    }
    return value;
  }

  private static boolean hasControl(String value, boolean multiline) {
    return value
        .codePoints()
        .anyMatch(c -> Character.isISOControl(c) && !(multiline && (c == '\n' || c == '\r' || c == '\t')));
  }
}
