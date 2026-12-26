package vt.voyager.messaging_service.adapter.outbound.client;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vt.voyager.messaging_service.domain.exception.RevocationUnavailableException;
import vt.voyager.messaging_service.domain.port.TokenRevocationPort;
import vt.voyager.messaging_service.domain.value.UserId;

/** Chỉ đọc danh sách thu hồi do user-service ghi: revoked:sid:*, revoked:user:*. */
@Component
@RequiredArgsConstructor
public class RedisTokenRevocationAdapter implements TokenRevocationPort {
  private final StringRedisTemplate redis;

  @Override
  public boolean isRevoked(String sessionId, UserId userId, Instant issuedAt) {
    try {
      if (sessionId != null && redis.hasKey(sessionKey(sessionId))) {
        return true;
      }
      String since = redis.opsForValue().get(userKey(userId));
      return since != null && issuedAt.isBefore(Instant.parse(since));
    } catch (DataAccessException e) {
      throw new RevocationUnavailableException(e);
    }
  }

  private static String sessionKey(String sessionId) {
    return "revoked:sid:" + sessionId;
  }

  private static String userKey(UserId userId) {
    return "revoked:user:" + userId.value();
  }
}
