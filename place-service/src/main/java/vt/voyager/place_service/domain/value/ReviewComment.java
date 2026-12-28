package vt.voyager.place_service.domain.value;

import vt.voyager.place_service.domain.exception.InvalidReviewException;

/** Nhận xét chung: 10 đến 2.000 ký tự sau khi bỏ khoảng trắng hai đầu. */
public record ReviewComment(String value) {

  public ReviewComment {
    value = value == null ? "" : value.strip();
    int length = value.codePointCount(0, value.length());
    // Ký tự NUL thì PostgreSQL không lưu được.
    if (length < 10 || length > 2000 || value.indexOf('\0') >= 0) {
      throw new InvalidReviewException("comment", "Nhận xét dài từ 10 đến 2.000 ký tự");
    }
  }
}
