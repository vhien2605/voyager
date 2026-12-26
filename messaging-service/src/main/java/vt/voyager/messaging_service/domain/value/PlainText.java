package vt.voyager.messaging_service.domain.value;

import java.util.Set;

/** Phần cần dùng của PlainText bên user-service, thêm kiểm surrogate lẻ. */
final class PlainText {
  /** Được xếp là chữ hay ký hiệu nhưng không vẽ ra gì. */
  private static final Set<Integer> BLANK = Set.of(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0);

  private PlainText() {}

  /** NUL không phải chữ người dùng gõ được, nên từ chối. */
  static boolean hasNul(String text) {
    return text.indexOf(0) >= 0;
  }

  /** codePoints() gộp cặp hợp lệ thành một điểm mã, nên surrogate còn lại là nửa lẻ. */
  static boolean hasHalfSurrogate(String text) {
    return text.codePoints().anyMatch(point -> Character.getType(point) == Character.SURROGATE);
  }

  /**
   * Có ít nhất một điểm mã nhìn thấy được, cùng quy tắc với UI. Điểm mã Java chưa biết (chưa gán, ví
   * dụ emoji mới hơn JDK) tính là nhìn thấy, trừ vùng bị bỏ qua khi hiển thị; dấu đứng một mình thì
   * không.
   */
  static boolean isVisible(String text) {
    return text.codePoints()
        .anyMatch(
            point ->
                !BLANK.contains(point)
                    && !isReservedIgnorable(point)
                    && switch (Character.getType(point)) {
                      case Character.CONTROL,
                              Character.FORMAT,
                              Character.SURROGATE,
                              Character.PRIVATE_USE,
                              Character.SPACE_SEPARATOR,
                              Character.LINE_SEPARATOR,
                              Character.PARAGRAPH_SEPARATOR,
                              Character.NON_SPACING_MARK,
                              Character.COMBINING_SPACING_MARK,
                              Character.ENCLOSING_MARK ->
                          false;
                      default -> true;
                    });
  }

  /**
   * Các ô để dành thuộc Default_Ignorable_Code_Point (regex của Java không có thuộc tính này). Phần
   * đã gán của thuộc tính đó đều đã bị loại theo nhóm ký tự hoặc BLANK.
   */
  private static boolean isReservedIgnorable(int point) {
    return point == 0x2065
        || point >= 0xFFF0 && point <= 0xFFF8
        || point >= 0xE0000 && point <= 0xE0FFF;
  }
}
