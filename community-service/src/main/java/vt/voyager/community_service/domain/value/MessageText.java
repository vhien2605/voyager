package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Chữ của một tin, giữ đúng như đã gõ: 1 đến 2.000 điểm mã, có ít nhất một ký tự nhìn thấy. */
public record MessageText(String value) {
  private static final int MAX = 2000;

  public MessageText {
    if (value == null
        || value.codePointCount(0, value.length()) > MAX
        || PlainText.hasNul(value)
        || PlainText.hasHalfSurrogate(value)
        || !PlainText.isVisible(value)) {
      // Không đưa nội dung tin vào lỗi.
      throw new InvalidFieldException("text");
    }
  }
}
