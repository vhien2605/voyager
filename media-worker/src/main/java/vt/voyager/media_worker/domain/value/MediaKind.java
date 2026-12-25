package vt.voyager.media_worker.domain.value;

/** Loại yêu cầu; mỗi loại có giới hạn điểm ảnh riêng, kiểm trước khi giải mã. */
public enum MediaKind {
  AVATAR(25_000_000),
  IMAGE(52_000_000),
  // Video giới hạn theo thời lượng (VideoInfo), không theo điểm ảnh.
  VIDEO(Long.MAX_VALUE);

  private final long maxPixels;

  MediaKind(long maxPixels) {
    this.maxPixels = maxPixels;
  }

  public long maxPixels() {
    return maxPixels;
  }
}
