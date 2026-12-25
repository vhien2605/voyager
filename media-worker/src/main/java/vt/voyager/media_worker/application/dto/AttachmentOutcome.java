package vt.voyager.media_worker.application.dto;

/**
 * {@code failureCode} null là đã lưu hai file; {@code width}, {@code height} của bản lớn; {@code
 * durationMs} chỉ có ở video.
 */
public record AttachmentOutcome(int width, int height, Integer durationMs, String failureCode) {
  public static AttachmentOutcome stored(int width, int height, Integer durationMs) {
    return new AttachmentOutcome(width, height, durationMs, null);
  }

  public static AttachmentOutcome failed(String code) {
    return new AttachmentOutcome(0, 0, null, code);
  }
}
