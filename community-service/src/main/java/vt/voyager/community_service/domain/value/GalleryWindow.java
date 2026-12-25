package vt.voyager.community_service.domain.value;

import vt.voyager.community_service.domain.exception.InvalidFieldException;

/** Một trang xem lại; {@code after} null là trang đầu. */
public record GalleryWindow(GalleryCursor after, int size) {
  private static final int MAX_SIZE = 30;

  public static GalleryWindow of(GalleryCursor after, Integer size) {
    int count = size == null ? MAX_SIZE : size;
    if (count < 1 || count > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    return new GalleryWindow(after, count);
  }
}
