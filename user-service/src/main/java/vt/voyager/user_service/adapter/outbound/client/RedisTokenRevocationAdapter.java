package vt.voyager.user_service.adapter.outbound.client;

import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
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
      redis.opsForValue().set("revoked:user:" + userId.value(), issuedBefore.toString(), TTL);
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
