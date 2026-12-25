package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/**
 * Một trang tin: các số nằm trong khoảng ({@code above}, {@code below}), tối đa {@code size};
 * {@code newest} thì lấy từ đầu lớn của khoảng.
 */
public record MessageWindow(long above, long below, boolean newest, int size) {
  private static final int MAX_SIZE = 50;

  public static MessageWindow of(Long before, Long after, Long around, Integer size) {
    int count = size == null ? MAX_SIZE : size;
    if (count < 1 || count > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    requirePositive("before", before);
    requirePositive("after", after);
    requirePositive("around", around);
    if (before != null && (after != null || around != null)) {
      throw new InvalidFieldException("before");
    }
    if (after != null && around != null) {
      throw new InvalidFieldException("around");
    }
    if (before != null) {
      return new MessageWindow(0, before, true, count);
    }
    if (after != null) {
      return new MessageWindow(after, Long.MAX_VALUE, false, count);
    }
    if (around != null) {
      return new MessageWindow(Math.max(1, around - count / 2) - 1, Long.MAX_VALUE, false, count);
    }
    return new MessageWindow(0, Long.MAX_VALUE, true, count);
  }

  private static void requirePositive(String field, Long value) {
    if (value != null && value < 1) {
      throw new InvalidFieldException(field);
    }
  }
}
