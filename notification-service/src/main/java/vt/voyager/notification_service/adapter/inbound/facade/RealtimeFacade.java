package vt.voyager.notification_service.adapter.inbound.facade;

import vt.voyager.notification_service.adapter.inbound.restful.dto.response.TicketResponse;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.UnreadCountResponse;
import vt.voyager.notification_service.application.dto.BellSnapshot;
import vt.voyager.notification_service.application.port.inbound.BellPort;
import vt.voyager.notification_service.application.port.inbound.PresencePort;
import vt.voyager.notification_service.application.port.inbound.RealtimePort;
import vt.voyager.notification_service.domain.port.ClientChannel;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeFacade {
  /** Một vòng lâu hơn thế này là đang tụt lại: gộp phần còn chờ. */
  private static final Duration SLOW = Duration.ofSeconds(1);

  private static final int MAX_WAITING = 100;

  private final RealtimePort realtime;
  private final BellPort bell;
  private final PresencePort presence;

  /** Có mặt khi người đó còn một luồng đẩy đang chạy; chỉ sửa bên trong compute của người đó. */
  private final Map<UserId, Outbox> outboxes = new ConcurrentHashMap<>();

  private static final class Outbox {
    /** Mỗi thay đổi một mục: id dòng mới, rỗng nếu chỉ cần đẩy lại số chưa đọc. */
    private final Deque<Optional<Long>> waiting = new ArrayDeque<>();

    /** Dòng bị gỡ trong lúc vòng hiện tại đang đọc: không được báo là mới nữa. */
    private final Set<Long> removed = new HashSet<>();
  }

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

  /**
   * Không gọi mạng hay database ở đây: người gọi là consumer chưa ack. Tin gỡ đi ngay, phần cần đọc
   * database và user-service để cho một luồng riêng của người nhận; chỉ luồng đó đẩy số chưa đọc,
   * nên số đẩy sau cùng luôn là số mới nhất.
   */
  private void announce(BellChange change) {
    UserId user = change.recipient();
    if (!realtime.isConnected(user)) {
      return;
    }
    var start = new AtomicBoolean();
    outboxes.compute(
        user,
        (key, existing) -> {
          var box = existing;
          if (box == null) {
            box = new Outbox();
            start.set(true);
          }
          for (long id : change.removed()) {
            box.removed.add(id);
            box.waiting.remove(Optional.of(id));
            realtime.send(user, "notification.removed", new Removed(id));
          }
          box.waiting.add(Optional.ofNullable(change.created()));
          return box;
        });
    if (start.get()) {
      Thread.startVirtualThread(() -> drain(user));
    }
  }

  private void drain(UserId user) {
    boolean behind = false;
    for (var ids = next(user, behind); ids != null; ids = next(user, behind)) {
      long started = System.nanoTime();
      try {
        deliver(user, bell.current(user.value(), ids));
      } catch (RuntimeException e) {
        log.warn("Không đẩy được tin thông báo: {}", e.getMessage());
      }
      behind = System.nanoTime() - started >= SLOW.toNanos();
    }
  }

  /**
   * Việc của vòng kế tiếp: thường là một thay đổi. Đang tụt lại thì gộp hết, chỉ báo dòng mới nhất và
   * đẩy một số chưa đọc. Trả null khi hết việc.
   */
  private List<Long> next(UserId user, boolean behind) {
    var ids = new ArrayList<Long>();
    var left =
        outboxes.computeIfPresent(
            user,
            (key, box) -> {
              if (box.waiting.isEmpty() || !realtime.isConnected(user)) {
                return null;
              }
              box.removed.clear();
              if (behind || box.waiting.size() > MAX_WAITING) {
                box.waiting.stream()
                    .flatMap(Optional::stream)
                    .reduce((first, second) -> second)
                    .ifPresent(ids::add);
                box.waiting.clear();
              } else {
                box.waiting.poll().ifPresent(ids::add);
              }
              return box;
            });
    return left == null ? null : ids;
  }

  private void deliver(UserId user, BellSnapshot now) {
    outboxes.computeIfPresent(
        user,
        (key, box) -> {
          now.lines().stream()
              .filter(line -> !box.removed.contains(line.id()))
              .forEach(
                  line ->
                      realtime.send(user, "notification.created", NotificationFacade.line(line)));
          realtime.send(user, "notification.unread", new UnreadCountResponse(now.unread()));
          return box;
        });
  }
}
