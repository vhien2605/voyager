package vt.voyager.media_worker.domain.value;

/**
 * Những gì đọc được từ một file video, kèm luật về thời lượng. {@code pictureStream} null là không
 * có hình thật (ảnh bìa trong file nhạc không tính); {@code seconds} null là file không khai.
 */
public record VideoInfo(Integer pictureStream, Double seconds, boolean hdr, int width, int height) {
  private static final long MAX_SECONDS = 180;
  // Kết quả dài hơn mức này thì quá giới hạn, bất kể file gốc khai gì.
  private static final double MAX_RESULT_SECONDS = 181.5;

  /** Thời lượng làm tròn xuống giây quá 180. */
  public boolean tooLong() {
    return seconds != null && Math.floor(seconds) > MAX_SECONDS;
  }

  /** {@code result} là file đã đổi từ file này. */
  public boolean resultTooLong(VideoInfo result) {
    return result.seconds > MAX_RESULT_SECONDS || (seconds == null && result.tooLong());
  }

  /** File cụt: FFmpeg vẫn thoát êm nhưng kết quả ngắn hơn quá 1 giây và quá 2 phần trăm. */
  public boolean cutOff(VideoInfo result) {
    return seconds != null
        && seconds - result.seconds > 1
        && seconds - result.seconds > seconds * 0.02;
  }
}
