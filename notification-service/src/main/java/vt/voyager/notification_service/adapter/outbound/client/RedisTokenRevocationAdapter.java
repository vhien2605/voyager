package vt.voyager.notification_service.adapter.outbound.client;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vt.voyager.notification_service.domain.exception.RevocationUnavailableException;
import vt.voyager.notification_service.domain.port.TokenRevocationPort;
import vt.voyager.notification_service.domain.value.UserId;

/** Chỉ đọc danh sách thu hồi do user-service ghi: revoked:sid:*, revoked:user:*. */
@Component
@RequiredArgsConstructor
public class RedisTokenRevocationAdapter implements TokenRevocationPort {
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
}
