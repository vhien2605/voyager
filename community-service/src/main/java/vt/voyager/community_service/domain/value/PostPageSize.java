package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Số bài một trang: 1 tới 20, không nói thì 10. */
public final class PostPageSize {
  private static final int DEFAULT = 10;
  private static final int MAX = 20;

  private PostPageSize() {}

  public static int of(Integer size) {
    int count = size == null ? DEFAULT : size;
    if (count < 1 || count > MAX) {
      throw new InvalidFieldException("size");
    }
    return count;
  }
}
