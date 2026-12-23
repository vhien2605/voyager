package vt.voyager.notification_service.domain.port;

import vt.voyager.notification_service.domain.value.LoginSession;
import java.time.Duration;
import java.util.Optional;

/** Nơi giữ vé mở WebSocket. */
public interface TicketPort {
  void save(String ticket, LoginSession session, Duration ttl);

  /** Lấy ra là xoá, hai người cùng lấy thì chỉ một người được. */
  Optional<LoginSession> take(String ticket);
}
