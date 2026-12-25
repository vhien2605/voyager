package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Chữ của một bình luận: 1 đến 2.000 điểm mã, cùng cách kiểm như {@link PostText}. */
public record CommentText(String value) {
  private static final int MAX = 2000;

  public CommentText {
    if (value == null
        || value.codePointCount(0, value.length()) > MAX
        || PlainText.hasNul(value)
        || PlainText.hasHalfSurrogate(value)
        || !PlainText.isVisible(value)) {
      // Không đưa nội dung vào lỗi.
      throw new InvalidFieldException("text");
    }
  }
}
