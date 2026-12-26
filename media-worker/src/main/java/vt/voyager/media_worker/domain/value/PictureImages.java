package vt.voyager.media_worker.domain.value;

/**
 * Ba cỡ JPEG của ảnh trong tin nhắn hoặc bài viết; {@code width}, {@code height} là của bản lớn.
 */
public record PictureImages(byte[] large, byte[] medium, byte[] small, int width, int height) {
  public static final int LARGE_EDGE = 2048;
  public static final int MEDIUM_EDGE = 1080;
  public static final int SMALL_EDGE = 480;
}
