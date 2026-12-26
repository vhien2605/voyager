package vt.voyager.recommend_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;

/** Mốc đã đối chiếu xong với một nguồn. Chưa có mốc nghĩa là đang (hoặc phải) dựng lại. */
public final class SyncMark implements Aggregate<String> {
  private static final Duration OVERLAP = Duration.ofMinutes(10);
  /** Nguồn chỉ giữ danh sách đã xoá 30 ngày. */
  private static final Duration OLDEST = Duration.ofDays(30);

  private final String source;
  private Instant mark;

  private SyncMark(String source, Instant mark) {
    this.source = source;
    this.mark = mark;
  }

  public static SyncMark unknown(String source) {
    return new SyncMark(source, null);
  }

  public static SyncMark restore(String source, Instant mark) {
    return new SyncMark(source, mark);
  }

  @Override
  public String id() {
    return source;
  }

  public Instant mark() {
    return mark;
  }

  /** Sai: đang dựng lại, chỉ mục chưa đủ để trả lời. */
  public boolean isReady() {
    return mark != null;
  }

  public boolean needsRebuild(Instant now) {
    return mark == null || mark.isBefore(now.minus(OLDEST));
  }

  /** Lượt đầu sau khi service khởi động, và cách mốc đủ {@code every}. */
  public boolean isDue(Instant now, Instant startedAt, Duration every) {
    return mark == null || mark.isBefore(startedAt) || !now.isBefore(mark.plus(every));
  }

  public Instant readFrom() {
    return mark == null ? Instant.EPOCH : mark.minus(OVERLAP);
  }

  public void startRebuild() {
    mark = null;
  }

  /** {@code began}: lúc lượt vừa xong bắt đầu, để thay đổi trong lúc chạy được đọc lại. */
  public void complete(Instant began) {
    mark = began;
  }
}
