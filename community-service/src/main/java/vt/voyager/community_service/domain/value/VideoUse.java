package vt.voyager.community_service.domain.value;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Một lượt video: lúc xin link, lúc gửi ({@code null} là chưa gửi). */
public record VideoUse(Instant askedAt, Instant sentAt) {
  public static final int MAX_IN_USE = 20;
  private static final Duration COUNTS_AFTER_SENT = Duration.ofHours(24);

  /** Từ lúc này lượt không còn tính. */
  private Instant freeAt() {
    return sentAt == null
        ? askedAt.plus(Attachment.SEND_WITHIN)
        : sentAt.plus(COUNTS_AFTER_SENT);
  }

  /** Trống khi còn lượt, nếu không thì lúc sớm nhất có lượt trống. */
  public static Optional<Instant> nextFreeSlot(List<VideoUse> uses, Instant now) {
    var counting = uses.stream().map(VideoUse::freeAt).filter(now::isBefore).sorted().toList();
    return counting.size() < MAX_IN_USE
        ? Optional.empty()
        : Optional.of(counting.get(counting.size() - MAX_IN_USE));
  }
}
