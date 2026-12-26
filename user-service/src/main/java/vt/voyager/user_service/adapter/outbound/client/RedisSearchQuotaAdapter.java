package vt.voyager.user_service.adapter.outbound.client;

import java.time.Duration;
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
import vt.voyager.user_service.domain.port.SearchQuotaPort;
import vt.voyager.user_service.domain.value.UserId;

/**
 * Cửa sổ trượt trên sorted set, như của community-service. Đếm rồi thêm trong một script nguyên tử,
 * nên gửi song song không lọt quá giới hạn. Redis ngừng thì cho tìm.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisSearchQuotaAdapter implements SearchQuotaPort {
  private static final int MAX = 120;
  private static final Duration WINDOW = Duration.ofSeconds(60);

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
  public Optional<Instant> take(UserId user, Instant now) {
    try {
      long retryAt =
          redis.execute(
              TAKE,
              List.of("user:search-quota:" + user.value()),
              Long.toString(now.toEpochMilli()),
              Long.toString(WINDOW.toMillis()),
              Integer.toString(MAX),
              UUID.randomUUID().toString());
      return retryAt == 0 ? Optional.empty() : Optional.of(Instant.ofEpochMilli(retryAt));
    } catch (DataAccessException e) {
      log.warn("Redis chưa trả lời, bỏ giới hạn tìm người cho lần này");
      return Optional.empty();
    }
  }
}
