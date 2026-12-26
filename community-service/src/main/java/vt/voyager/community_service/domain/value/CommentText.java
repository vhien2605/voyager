package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Chữ của một bình luận: 1 đến 2.000 điểm mã, cùng cách kiểm như {@link PostText}. */
public record CommentText(String value) {
  private static final int MAX = 2000;

  /** Chữ sẽ lưu. Bình luận có ảnh thì không cần chữ: thiếu hoặc trống thì lưu rỗng. */
  public static String bodyOf(String value, boolean withPicture) {
    if (withPicture && (value == null || (acceptable(value) && !PlainText.isVisible(value)))) {
      return "";
    }
    return new CommentText(value).value();
  }

  private static boolean acceptable(String value) {
    return value.codePointCount(0, value.length()) <= MAX
        && !PlainText.hasNul(value)
        && !PlainText.hasHalfSurrogate(value);
  }

  public CommentText {
    if (value == null || !acceptable(value) || !PlainText.isVisible(value)) {
      // Không đưa nội dung vào lỗi.
      throw new InvalidFieldException("text");
    }
  }
}
