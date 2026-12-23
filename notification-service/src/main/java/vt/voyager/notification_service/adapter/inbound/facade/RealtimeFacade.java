package vt.voyager.notification_service.adapter.inbound.facade;

import vt.voyager.notification_service.adapter.inbound.restful.dto.response.TicketResponse;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.UnreadCountResponse;
import vt.voyager.notification_service.application.port.inbound.BellPort;
import vt.voyager.notification_service.application.port.inbound.PresencePort;
import vt.voyager.notification_service.application.port.inbound.RealtimePort;
import vt.voyager.notification_service.domain.port.ClientChannel;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeFacade {
  /** Khoá theo người nhận, chia sọc để không phải giữ một khoá cho mỗi người. */
  private final ReentrantLock[] locks =
      IntStream.range(0, 64).mapToObj(i -> new ReentrantLock()).toArray(ReentrantLock[]::new);

  private final RealtimePort realtime;
  private final BellPort bell;
  private final PresencePort presence;

  private record Removed(long id) {}

  public TicketResponse issueTicket(UUID me, String sessionId, Instant issuedAt) {
    var ticket = realtime.issueTicket(new LoginSession(new UserId(me), sessionId, issuedAt));
    return new TicketResponse(ticket.ticket(), ticket.expiresAt());
  }

  public Optional<LoginSession> redeem(String ticket) {
    return realtime.redeem(ticket);
  }

  public void connect(LoginSession session, ClientChannel channel) {
    if (realtime.connect(session, channel)) {
      presence.connected(session.userId(), channel.id());
    }
  }

  public void disconnect(LoginSession session, String channelId) {
    realtime.disconnect(session.userId(), channelId);
    presence.disconnected(session.userId());
  }

  public void closeRevoked() {
    realtime.closeRevoked().forEach(presence::sessionRevoked);
  }

  public void ping() {
    realtime.ping();
  }

  /** Gọi sau khi commit; lỗi ở đây không được làm hỏng việc đã lưu. */
  public void announce(List<BellChange> changes) {
    changes.forEach(this::announce);
  }

  public void unreadChanged(UUID me) {
    announce(new BellChange(new UserId(me), null, List.of()));
  }

  private void announce(BellChange change) {
    UserId user = change.recipient();
    if (!realtime.isConnected(user)) {
      return;
    }
    // Đếm và đẩy trong cùng khoá: số đẩy sau cùng luôn là số mới nhất trong database.
    var lock = locks[Math.floorMod(user.hashCode(), locks.length)];
    lock.lock();
    try {
      change.removed().forEach(id -> realtime.send(user, "notification.removed", new Removed(id)));
      if (change.created() != null) {
        bell.line(user.value(), change.created())
            .ifPresent(
                line ->
                    realtime.send(user, "notification.created", NotificationFacade.line(line)));
      }
      realtime.send(
          user, "notification.unread", new UnreadCountResponse(bell.unreadCount(user.value())));
    } catch (RuntimeException e) {
      log.warn("Không đẩy được tin thông báo: {}", e.getMessage());
    } finally {
      lock.unlock();
    }
  }
}
