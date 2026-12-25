package vt.voyager.media_worker.application.dto;

/** {@code failureCode} null là đã lưu hai file; {@code width}, {@code height} của bản lớn. */
public record PictureOutcome(int width, int height, String failureCode) {
  public static PictureOutcome stored(int width, int height) {
    return new PictureOutcome(width, height, null);
  }

  public static PictureOutcome failed(String code) {
    return new PictureOutcome(0, 0, code);
  }
}
