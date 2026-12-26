package vt.voyager.messaging_service.domain.value;

import vt.voyager.messaging_service.domain.exception.InvalidFieldException;

/** Một trang của danh sách; {@code after} null là trang đầu. */
public record ListWindow(PageCursor after, int size) {
  private static final int MAX_SIZE = 20;

  public static ListWindow of(PageCursor after, Integer size) {
    int count = size == null ? MAX_SIZE : size;
    if (count < 1 || count > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    return new ListWindow(after, count);
  }
}
