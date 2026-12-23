package vt.voyager.notification_service.adapter.outbound.client;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vt.voyager.notification_service.domain.exception.RevocationUnavailableException;
import vt.voyager.notification_service.domain.port.TokenRevocationPort;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.UserId;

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

  @Override
  public Set<LoginSession> revoked(Collection<LoginSession> sessions) {
    var keys =
        sessions.stream()
            .flatMap(it -> Stream.of(sessionKey(it.sessionId()), userKey(it.userId())))
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    List<String> values;
    try {
      values = redis.opsForValue().multiGet(keys);
    } catch (DataAccessException e) {
      throw new RevocationUnavailableException(e);
    }
    var found = new HashMap<String, String>();
    for (int i = 0; i < keys.size(); i++) {
      if (values.get(i) != null) {
        found.put(keys.get(i), values.get(i));
      }
    }
    return sessions.stream()
        .filter(
            it -> {
              String since = found.get(userKey(it.userId()));
              return found.containsKey(sessionKey(it.sessionId()))
                  || since != null && it.issuedAt().isBefore(Instant.parse(since));
            })
        .collect(Collectors.toSet());
  }

  private static String sessionKey(String sessionId) {
    return sessionId == null ? null : "revoked:sid:" + sessionId;
  }

  private static String userKey(UserId userId) {
    return "revoked:user:" + userId.value();
  }
}
