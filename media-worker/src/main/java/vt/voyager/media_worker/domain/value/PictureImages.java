package vt.voyager.media_worker.domain.value;

/** Hai cỡ JPEG của ảnh trong tin nhắn; {@code width}, {@code height} là của bản lớn. */
public record PictureImages(byte[] large, byte[] small, int width, int height) {
  public static final int LARGE_EDGE = 2048;
  public static final int SMALL_EDGE = 480;
}
