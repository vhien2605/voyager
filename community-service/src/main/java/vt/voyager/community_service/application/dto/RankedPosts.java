package vt.voyager.community_service.application.dto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Một lần xếp hạng được giữ lại để dùng lại (ADR-011). Quyền xem không nằm ở đây.
 *
 * @param rankedAt lúc bắt đầu gom tín hiệu, để việc chạy trước mà xong sau không đè bản mới hơn
 * @param mark dấu của {@link #markOf}, {@value #MARK_LENGTH} ký tự
 */
public record RankedPosts(List<UUID> ids, Instant rankedAt, String mark) {
  public static final int MARK_LENGTH = 16;

  private static final Duration REUSE = Duration.ofMinutes(2);
  private static final Duration REFRESH_AFTER = Duration.ofSeconds(30);
  /** Quá mốc này thì không dùng nữa, kể cả khi không tính lại được. */
  public static final Duration KEEP = Duration.ofMinutes(30);

  /** Dấu của những gì người đó chọn: đổi sở thích hay công tắc thì dấu khác. */
  public static String markOf(FeedProfile profile) {
    var chosen =
        profile.personalized()
            ? "on|"
                + String.join(",", profile.interests().stream().sorted().toList())
                + "|"
                + String.join(",", profile.styles().stream().sorted().toList())
            : "off";
    try {
      var digest =
          MessageDigest.getInstance("SHA-256").digest(chosen.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, MARK_LENGTH / 2);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Đủ mới để dùng ngay, không hỏi lại. */
  public boolean reusable(String current, Instant now) {
    return within(current, now, REUSE);
  }

  /** Còn dùng được nhưng nên tính lại ở nền. */
  public boolean aging(Instant now) {
    return Duration.between(rankedAt, now).compareTo(REFRESH_AFTER) > 0;
  }

  /** Dùng tạm khi không tính lại được. */
  public boolean usableAsFallback(String current, Instant now) {
    return within(current, now, KEEP);
  }

  private boolean within(String current, Instant now, Duration age) {
    return mark.equals(current) && Duration.between(rankedAt, now).compareTo(age) <= 0;
  }
}
