package vt.voyager.community_service.domain.value;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 50 bài trong bất kỳ 24 giờ nào, kể cả bài chia sẻ; xoá bài không trả lại lượt. */
public final class PostLimit {
  public static final int MAX = 50;
  public static final Duration WINDOW = Duration.ofHours(24);

  private PostLimit() {}

  /** Trống khi còn lượt, nếu không thì lúc sớm nhất đăng tiếp được. */
  public static Optional<Instant> retryAt(List<Instant> sends, Instant now) {
    var counting =
        sends.stream().map(it -> it.plus(WINDOW)).filter(now::isBefore).sorted().toList();
    return counting.size() < MAX
        ? Optional.empty()
        : Optional.of(counting.get(counting.size() - MAX));
  }
}
