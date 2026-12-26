package vt.voyager.messaging_service.domain.value;

import vt.voyager.messaging_service.domain.exception.InvalidFieldException;

/** Chữ của một tin, giữ đúng như đã gõ: 1 đến 2.000 điểm mã, có ít nhất một ký tự nhìn thấy. */
public record MessageText(String value) {
  private static final int MAX = 2000;

  /** Chữ sẽ lưu. Tin có file thì không cần chữ: thiếu hoặc chỉ có khoảng trắng thì lưu rỗng. */
  public static String bodyOf(String value, boolean withFiles) {
    if (withFiles
        && (value == null || (acceptable(value) && !PlainText.isVisible(value)))) {
      return "";
    }
    return new MessageText(value).value();
  }

  private static boolean acceptable(String value) {
    return value.codePointCount(0, value.length()) <= MAX
        && !PlainText.hasNul(value)
        && !PlainText.hasHalfSurrogate(value);
  }

  public MessageText {
    if (value == null || !acceptable(value) || !PlainText.isVisible(value)) {
      // Không đưa nội dung tin vào lỗi.
      throw new InvalidFieldException("text");
    }
  }
}
