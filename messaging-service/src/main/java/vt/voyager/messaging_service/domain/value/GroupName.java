package vt.voyager.messaging_service.domain.value;

import vt.voyager.messaging_service.domain.exception.InvalidFieldException;

/** Đã cắt khoảng trắng hai đầu: 1 đến 50 điểm mã, có ký tự nhìn thấy, không ký tự điều khiển. */
public record GroupName(String value) {
  private static final int MAX = 50;

  public GroupName {
    value = value == null ? "" : value.strip();
    if (value.codePointCount(0, value.length()) > MAX
        || value.codePoints().anyMatch(Character::isISOControl)
        || PlainText.hasHalfSurrogate(value)
        || !PlainText.isVisible(value)) {
      throw new InvalidFieldException("name");
    }
  }
}
