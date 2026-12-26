package vt.voyager.community_service.adapter.outbound.client;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Cửa sổ trượt trên sorted set. Đếm rồi thêm trong một script nguyên tử, nên gửi song song không lọt
 * quá giới hạn. Không dùng RedisRateLimiter của Spring Cloud Gateway: nó nạp lại theo giây (ADR-003).
 * Mỗi loại việc và mỗi người một khoá. Redis ngừng thì cho làm.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisActionQuotaAdapter implements ActionQuotaPort {
  /** Trả 0 khi được làm, ngược lại giờ (mili giây) lần cũ nhất ra khỏi cửa sổ. */
  private static final RedisScript<Long> TAKE =
      RedisScript.of(
          """
          local now, window = tonumber(ARGV[1]), tonumber(ARGV[2])
          redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
          if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[3]) then
            return tonumber(redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')[2]) + window
          end
          redis.call('ZADD', KEYS[1], now, ARGV[4])
          redis.call('PEXPIRE', KEYS[1], window)
          return 0
          """,
          Long.class);

  private final StringRedisTemplate redis;

  @Override
  public Optional<Instant> take(ActionLimit limit, UserId user, Instant now) {
    try {
      long retryAt =
          redis.execute(
              TAKE,
              List.of(key(limit) + user.value()),
              Long.toString(now.toEpochMilli()),
              Long.toString(limit.window().toMillis()),
              Integer.toString(limit.max()),
              UUID.randomUUID().toString());
      return retryAt == 0 ? Optional.empty() : Optional.of(Instant.ofEpochMilli(retryAt));
    } catch (DataAccessException e) {
      log.warn("Redis chưa trả lời, bỏ giới hạn {} cho lần này", name(limit));
      return Optional.empty();
    }
  }

  private static String key(ActionLimit limit) {
    return switch (limit) {
      case COMMENT -> "community:comment-quota:";
      case REACTION -> "community:reaction-quota:";
      case SEARCH -> "community:search-quota:";
      case SUGGEST -> "community:suggest-quota:";
    };
  }

  private static String name(ActionLimit limit) {
    return limit.max()
        + switch (limit) {
          case COMMENT -> " bình luận một phút";
          case REACTION -> " cảm xúc một phút";
          case SEARCH -> " lượt tìm bài một phút";
          case SUGGEST -> " lượt tìm hashtag một phút";
        };
  }
}
