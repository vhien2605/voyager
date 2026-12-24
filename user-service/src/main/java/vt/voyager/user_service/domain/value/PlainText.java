package vt.voyager.user_service.domain.value;

import java.util.Set;

/** Chữ người dùng gõ: ký tự điều khiển, ký tự ẩn và ký tự đổi chiều chữ. */
public final class PlainText {
  private static final int ZERO_WIDTH_JOINER = 0x200D;
  private static final int EMOJI_STYLE = 0xFE0F;
  private static final int BLACK_FLAG = 0x1F3F4;

  /** Được xếp là chữ hay ký hiệu nhưng không vẽ ra gì. */
  private static final Set<Integer> BLANK = Set.of(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0);

  private PlainText() {}

  public static boolean hasControl(String text) {
    return text.codePoints().anyMatch(Character::isISOControl);
  }

  /** PostgreSQL không lưu được NUL. */
  public static boolean hasNul(String text) {
    return text.indexOf(0) >= 0;
  }

  /** Bỏ ký tự định dạng (Cf), trừ chỗ nó ghép thành một emoji. */
  public static String withoutHidden(String text) {
    var kept = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); i += Character.charCount(text.codePointAt(i))) {
      int point = text.codePointAt(i);
      if (Character.getType(point) != Character.FORMAT
          || joinsEmoji(kept, text, i)
          || flagTag(kept, point)) {
        kept.appendCodePoint(point);
      }
    }
    return kept.toString();
  }

  /** Cho chữ không do người dùng gõ vào ô của mình: dọn chứ không từ chối. */
  public static String clean(String text) {
    var spaced = new StringBuilder(text.length());
    text.codePoints()
        .filter(point -> !Character.isISOControl(point) || Character.isWhitespace(point))
        .forEach(point -> spaced.appendCodePoint(Character.isISOControl(point) ? ' ' : point));
    return withoutHidden(spaced.toString()).strip();
  }

  /** Có ít nhất một chữ, số, dấu câu hay ký hiệu nhìn thấy được; dấu đứng một mình thì không. */
  public static boolean isVisible(String text) {
    return text.codePoints()
        .anyMatch(
            point ->
                !BLANK.contains(point)
                    && switch (Character.getType(point)) {
                      case Character.CONTROL,
                              Character.FORMAT,
                              Character.SURROGATE,
                              Character.UNASSIGNED,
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

  private static boolean joinsEmoji(CharSequence before, String text, int at) {
    if (text.codePointAt(at) != ZERO_WIDTH_JOINER || before.isEmpty() || at + 1 >= text.length()) {
      return false;
    }
    int previous = Character.codePointBefore(before, before.length());
    return (Character.isExtendedPictographic(previous)
            || Character.isEmojiModifier(previous)
            || previous == EMOJI_STYLE)
        && Character.isExtendedPictographic(text.codePointAt(at + 1));
  }

  /** Cờ vùng (ví dụ cờ xứ Anh) là cờ đen nối thêm các ký tự tag. */
  private static boolean flagTag(CharSequence before, int point) {
    if (!isTag(point) || before.isEmpty()) {
      return false;
    }
    int previous = Character.codePointBefore(before, before.length());
    return previous == BLACK_FLAG || isTag(previous);
  }

  private static boolean isTag(int point) {
    return point >= 0xE0020 && point <= 0xE007F;
  }
}
