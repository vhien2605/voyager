package vt.voyager.user_service.adapter.outbound.client;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.value.UserId;

/** Danh sách thu hồi dùng chung với api-gateway: revoked:sid:*, revoked:user:*. */
@Component
@RequiredArgsConstructor
public class RedisTokenRevocationAdapter implements TokenRevocationPort {

  /** Dài hơn access token (300 giây) một khoảng lệch đồng hồ. */
  private static final Duration TTL = Duration.ofSeconds(330);

  /** Độ dài cố định để so mốc thời gian bằng so chuỗi. */
  private static final DateTimeFormatter CUT_OFF =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

  /** Chỉ đẩy mốc tới, không kéo lùi; kiểm và ghi trong một thao tác nguyên tử. */
  private static final RedisScript<Void> KEEP_LATER =
      RedisScript.of(
          "local current = redis.call('get', KEYS[1]) "
              + "if not current or current < ARGV[1] then "
              + "redis.call('set', KEYS[1], ARGV[1], 'PX', ARGV[2]) end",
          Void.class);

  private final StringRedisTemplate redis;

  @Override
  public boolean isRevoked(String sessionId, UserId userId, Instant issuedAt) {
    try {
      if (sessionId != null && redis.hasKey("revoked:sid:" + sessionId)) {
        return true;
      }
      String since = redis.opsForValue().get("revoked:user:" + userId.value());
      return since != null && issuedAt.isBefore(Instant.parse(since));
    } catch (DataAccessException e) {
      throw new RevocationUnavailableException(e);
    }
  }

  @Override
  public void revokeUser(UserId userId, Instant issuedBefore) {
    try {
      redis.execute(
          KEEP_LATER,
          List.of("revoked:user:" + userId.value()),
          CUT_OFF.format(issuedBefore),
          Long.toString(TTL.toMillis()));
    } catch (DataAccessException e) {
      throw new RevocationUnavailableException(e);
    }
  }

  @Override
  public void revokeSession(String sessionId) {
    try {
      redis.opsForValue().set("revoked:sid:" + sessionId, "1", TTL);
    } catch (DataAccessException e) {
      throw new RevocationUnavailableException(e);
    }
  }
}
