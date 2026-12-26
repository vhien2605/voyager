package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Một trang người bày tỏ; {@code after} null là trang đầu. */
public record ReactorWindow(ReactorCursor after, int size) {
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 50;

  public static ReactorWindow of(ReactorCursor after, Integer size) {
    int count = size == null ? DEFAULT_SIZE : size;
    if (count < 1 || count > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    return new ReactorWindow(after, count);
  }
}
