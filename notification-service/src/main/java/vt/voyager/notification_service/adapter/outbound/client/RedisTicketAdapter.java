package vt.voyager.notification_service.adapter.outbound.client;

import vt.voyager.notification_service.domain.exception.TicketStoreUnavailableException;
import vt.voyager.notification_service.domain.port.TicketPort;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.UserId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis chỉ giữ mã băm của vé, kèm userId, iat và sid. */
@Component
@RequiredArgsConstructor
public class RedisTicketAdapter implements TicketPort {
  private final StringRedisTemplate redis;

  @Override
  public void save(String ticket, LoginSession session, Duration ttl) {
    String sid = session.sessionId() == null ? "" : session.sessionId();
    String value = session.userId().value() + " " + session.issuedAt() + " " + sid;
    try {
      redis.opsForValue().set(key(ticket), value, ttl);
    } catch (DataAccessException e) {
      throw new TicketStoreUnavailableException(e);
    }
  }

  @Override
  public Optional<LoginSession> take(String ticket) {
    String value;
    try {
      // GETDEL: hai kết nối cùng dùng một vé thì chỉ một bên lấy được.
      value = redis.opsForValue().getAndDelete(key(ticket));
    } catch (DataAccessException e) {
      throw new TicketStoreUnavailableException(e);
    }
    return Optional.ofNullable(value).map(RedisTicketAdapter::session);
  }

  private static LoginSession session(String value) {
    String[] parts = value.split(" ", 3);
    return new LoginSession(
        new UserId(UUID.fromString(parts[0])),
        parts[2].isEmpty() ? null : parts[2],
        Instant.parse(parts[1]));
  }

  private static String key(String ticket) {
    try {
      var hash =
          MessageDigest.getInstance("SHA-256").digest(ticket.getBytes(StandardCharsets.UTF_8));
      return "ws-ticket:" + Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
