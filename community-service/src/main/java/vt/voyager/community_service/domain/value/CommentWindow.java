package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Một trang bình luận; {@code after} null là trang đầu. */
public record CommentWindow(CommentCursor after, int size) {
  private static final int DEFAULT_SIZE = 10;
  private static final int MAX_SIZE = 20;

  public static CommentWindow of(CommentCursor after, Integer size) {
    int count = size == null ? DEFAULT_SIZE : size;
    if (count < 1 || count > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    return new CommentWindow(after, count);
  }
}
