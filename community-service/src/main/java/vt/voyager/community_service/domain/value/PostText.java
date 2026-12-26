package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Chữ của một bài, giữ đúng như đã gõ: 1 đến 5.000 điểm mã, có ít nhất một ký tự nhìn thấy. */
public record PostText(String value) {
  private static final int MAX = 5000;

  /** Chữ sẽ lưu. Bài có file hay bài gốc kèm theo thì không cần chữ: thiếu hoặc trống thì lưu rỗng. */
  public static String bodyOf(String value, boolean withOtherContent) {
    if (withOtherContent
        && (value == null || (acceptable(value) && !PlainText.isVisible(value)))) {
      return "";
    }
    return new PostText(value).value();
  }

  private static boolean acceptable(String value) {
    return value.codePointCount(0, value.length()) <= MAX
        && !PlainText.hasNul(value)
        && !PlainText.hasHalfSurrogate(value);
  }

  public PostText {
    if (value == null || !acceptable(value) || !PlainText.isVisible(value)) {
      // Không đưa nội dung bài vào lỗi.
      throw new InvalidFieldException("text");
    }
  }
}
