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
import java.util.LinkedHashSet;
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

  /** Dòng được gộp đẩy tối đa một lần trong khoảng này cho mỗi người. */
  private static final Duration MERGED_EVERY = Duration.ofSeconds(1);

  private final RealtimePort realtime;
  private final BellPort bell;
  private final PresencePort presence;

  /** Có mặt khi người đó còn một luồng đẩy đang chạy; chỉ sửa bên trong compute của người đó. */
  private final Map<UserId, Outbox> outboxes = new ConcurrentHashMap<>();

  /** Có mặt trong một giây sau lần đẩy dòng gộp; giữ các dòng gộp chờ lượt sau. */
  private final Map<UserId, Set<Long>> held = new ConcurrentHashMap<>();

  private static final class Outbox {
    private final Deque<Push> waiting = new ArrayDeque<>();

    /** Dòng bị gỡ trong lúc vòng hiện tại đang đọc: không được báo là mới nữa. */
    private final Set<Long> removed = new HashSet<>();
  }

  /** Một thay đổi: các dòng cần đẩy, rỗng nếu chỉ cần đẩy lại số chưa đọc. */
  private record Push(List<Long> ids, boolean merged) {}

  /** Việc của một vòng: dòng cần đọc, và trong đó dòng nào là dòng gộp. */
  private record Round(Set<Long> ids, Set<Long> merged) {}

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
    if (change.merged() && holdBack(user, change.created())) {
      return;
    }
    var ids = new ArrayList<Long>();
    if (change.created() != null) {
      ids.add(change.created());
    }
    enqueue(user, change.removed(), new Push(ids, change.merged()));
  }

  /** Trả false nếu cả giây qua chưa đẩy dòng gộp nào: đẩy ngay và mở một giây mới. */
  private boolean holdBack(UserId user, long id) {
    var open = new AtomicBoolean();
    held.compute(
        user,
        (key, ids) -> {
          if (ids == null) {
            open.set(true);
            return new LinkedHashSet<>();
          }
          ids.add(id);
          return ids;
        });
    if (open.get()) {
      Thread.startVirtualThread(() -> release(user));
    }
    return !open.get();
  }

  private void release(UserId user) {
    while (true) {
      try {
        Thread.sleep(MERGED_EVERY);
      } catch (InterruptedException e) {
        held.remove(user);
        return;
      }
      var due = new ArrayList<Long>();
      held.computeIfPresent(
          user,
          (key, ids) -> {
            if (ids.isEmpty()) {
              return null;
            }
            due.addAll(ids);
            ids.clear();
            return ids;
          });
      if (due.isEmpty()) {
        return;
      }
      enqueue(user, List.of(), new Push(due, true));
    }
  }

  /**
   * Không gọi mạng hay database ở đây: người gọi là consumer chưa ack. Tin gỡ đi ngay, phần cần đọc
   * database và user-service để cho một luồng riêng của người nhận; chỉ luồng đó đẩy số chưa đọc,
   * nên số đẩy sau cùng luôn là số mới nhất.
   */
  private void enqueue(UserId user, List<Long> removed, Push push) {
    var start = new AtomicBoolean();
    outboxes.compute(
        user,
        (key, existing) -> {
          var box = existing;
          if (box == null) {
            box = new Outbox();
            start.set(true);
          }
          for (long id : removed) {
            box.removed.add(id);
            box.waiting.forEach(it -> it.ids().remove(Long.valueOf(id)));
            realtime.send(user, "notification.removed", new Removed(id));
          }
          box.waiting.add(push);
          return box;
        });
    if (start.get()) {
      Thread.startVirtualThread(() -> drain(user));
    }
  }

  private void drain(UserId user) {
    boolean behind = false;
    for (var round = next(user, behind); round != null; round = next(user, behind)) {
      long started = System.nanoTime();
      try {
        deliver(user, bell.current(user.value(), round.ids()), round.merged());
      } catch (RuntimeException e) {
        log.warn("Không đẩy được tin thông báo: {}", e.getMessage());
      }
      behind = System.nanoTime() - started >= SLOW.toNanos();
    }
  }

  /**
   * Việc của vòng kế tiếp: thường là một thay đổi. Đang tụt lại thì gộp hết, chỉ báo dòng mới nhất,
   * các dòng gộp, và đẩy một số chưa đọc. Trả null khi hết việc.
   */
  private Round next(UserId user, boolean behind) {
    var round = new Round(new LinkedHashSet<>(), new HashSet<>());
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
                    .filter(it -> !it.merged())
                    .flatMap(it -> it.ids().stream())
                    .reduce((first, second) -> second)
                    .ifPresent(round.ids()::add);
                box.waiting.stream()
                    .filter(Push::merged)
                    .flatMap(it -> it.ids().stream())
                    .filter(id -> !round.ids().contains(id))
                    .toList()
                    .forEach(
                        id -> {
                          round.ids().add(id);
                          round.merged().add(id);
                        });
                box.waiting.clear();
              } else {
                var push = box.waiting.poll();
                round.ids().addAll(push.ids());
                if (push.merged()) {
                  round.merged().addAll(push.ids());
                }
              }
              return box;
            });
    return left == null ? null : round;
  }

  private void deliver(UserId user, BellSnapshot now, Set<Long> merged) {
    outboxes.computeIfPresent(
        user,
        (key, box) -> {
          now.lines().stream()
              .filter(line -> !box.removed.contains(line.id()))
              .forEach(
                  line ->
                      realtime.send(
                          user,
                          "notification.created",
                          NotificationFacade.line(line, merged.contains(line.id()))));
          realtime.send(user, "notification.unread", new UnreadCountResponse(now.unread()));
          return box;
        });
  }
}
