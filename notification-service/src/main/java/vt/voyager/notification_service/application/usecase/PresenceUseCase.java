package vt.voyager.notification_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import vt.voyager.notification_service.application.dto.PresenceChange;
import vt.voyager.notification_service.application.dto.PresenceSnapshot;
import vt.voyager.notification_service.application.port.inbound.PresencePort;
import vt.voyager.notification_service.domain.aggregate.Presence;
import vt.voyager.notification_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.notification_service.domain.port.FriendsPort;
import vt.voyager.notification_service.domain.port.PushPort;
import vt.voyager.notification_service.domain.repository.PresenceSettingRepository;
import vt.voyager.notification_service.domain.value.PushMessage;
import vt.voyager.notification_service.domain.value.UserId;

/**
 * Giữ đúng thứ tự: tin không mang dữ liệu tính sẵn. Danh sách bạn và cài đặt được đọc ngoài khoá,
 * kèm số phiên bản của những người liên quan; trong khoá của người nhận mới kiểm lại phiên bản, đọc
 * trạng thái online rồi gửi. Số đã đổi thì làm lại. Mỗi thay đổi đều kéo theo một lần báo sau đó,
 * nên tin cuối cùng người nhận thấy là tin đúng.
 */
public class PresenceUseCase implements PresencePort {
  private static final Duration STARTUP = Duration.ofSeconds(30);
  private static final Duration RETRY = Duration.ofSeconds(5);
  private static final String SNAPSHOT = "presence.snapshot";
  private static final String CHANGED = "presence.changed";
  private static final System.Logger LOG = System.getLogger(PresenceUseCase.class.getName());

  private final FriendsPort friends;
  private final PresenceSettingRepository settings;
  private final PushPort push;
  private final Clock clock;
  private final Executor executor;
  private final Instant startedAt;
  private final Presence presence = new Presence();

  /** Khoá theo người nhận, chia sọc; trong khoá không gọi mạng hay database. */
  private final ReentrantLock[] locks =
      IntStream.range(0, 64).mapToObj(i -> new ReentrantLock()).toArray(ReentrantLock[]::new);

  /** Tăng khi quan hệ hoặc cài đặt của một người đổi. */
  private final Map<UserId, Long> revisions = new ConcurrentHashMap<>();

  /** Người cần báo lại vì lần trước hỏng. */
  private final Set<UserId> pending = ConcurrentHashMap.newKeySet();

  /** Người vừa nhận "không biết": chưa được thêm chấm nào trước khi có snapshot. */
  private final Set<UserId> blind = ConcurrentHashMap.newKeySet();

  private boolean wasKnown;
  private Instant retriedAt = Instant.MIN;

  public PresenceUseCase(
      FriendsPort friends,
      PresenceSettingRepository settings,
      PushPort push,
      Clock clock,
      Executor executor) {
    this.friends = friends;
    this.settings = settings;
    this.push = push;
    this.clock = clock;
    this.executor = executor;
    this.startedAt = clock.instant();
  }

  @Override
  public boolean visible(UUID me) {
    return settings.visible(new UserId(me));
  }

  @Override
  public void changeVisibility(UUID me, boolean visible) {
    var user = new UserId(me);
    settings.save(user, visible);
    revise(user);
    executor.execute(
        () -> {
          guard(user, () -> announce(user, null));
          guard(user, () -> snapshot(user, null, false));
        });
  }

  @Override
  public void connected(UserId user, String channelId) {
    boolean arrived = presence.sync(user, () -> push.isConnected(user), clock.instant());
    executor.execute(
        () -> {
          if (arrived) {
            guard(user, () -> announce(user, null));
          }
          guard(user, () -> snapshot(user, channelId, false));
        });
  }

  @Override
  public void disconnected(UserId user) {
    presence.sync(user, () -> push.isConnected(user), clock.instant());
    locked(
        user,
        () -> {
          if (!push.isConnected(user)) {
            presence.forget(user);
            blind.remove(user);
          }
          return true;
        });
  }

  @Override
  public void sessionRevoked(UserId user) {
    if (presence.revoke(user, () -> push.isConnected(user))) {
      executor.execute(() -> guard(user, () -> announce(user, null)));
    }
  }

  @Override
  public void relationshipChanged(UserId one, UserId other, boolean ended) {
    // Xoá cache trước rồi mới tăng phiên bản: ai thấy phiên bản mới thì đọc được dữ liệu mới.
    friends.forget(one, other);
    revise(one);
    revise(other);
    if (ended) {
      // Không cần hỏi ai: tắt chấm ngay cả khi user-service đang ngừng.
      retract(one, other);
      retract(other, one);
    }
    // Event có thể tới sai thứ tự nên hỏi lại để báo theo quan hệ hiện tại.
    executor.execute(
        () -> {
          guard(one, () -> announce(one, Set.of(other)));
          guard(other, () -> announce(other, Set.of(one)));
        });
  }

  @Override
  public synchronized void tick() {
    var now = clock.instant();
    for (var user : presence.expire(push::isConnected, now)) {
      executor.execute(() -> guard(user, () -> announce(user, null)));
    }
    boolean known = known();
    if (known && !wasKnown) {
      // Hết 30 giây đầu: ai đang nối cũng nhận trạng thái thật.
      push.connections().stream()
          .map(it -> it.session().userId())
          .distinct()
          .forEach(
              user -> executor.execute(() -> guard(user, () -> snapshot(user, null, false))));
    } else if (known
        && (now.isBefore(retriedAt) || Duration.between(retriedAt, now).compareTo(RETRY) >= 0)) {
      retriedAt = now;
      for (var user : pending) {
        pending.remove(user);
        executor.execute(
            () -> {
              guard(user, () -> announce(user, null));
              guard(user, () -> snapshot(user, null, true));
            });
      }
    }
    wasKnown = known;
  }

  /** Báo cho người xem (hoặc chỉ {@code only}) sự thật hiện tại về {@code subject}. */
  private void announce(UserId subject, Set<UserId> only) {
    boolean stale = true;
    while (stale && known()) {
      long revision = revision(subject);
      boolean online = presence.isOnline(subject);
      boolean shown = settings.visible(subject);
      var viewers = new HashSet<>(presence.viewersOf(subject));
      Set<UserId> circle = Set.of();
      if (online && shown && (only == null || only.stream().anyMatch(push::isConnected))) {
        circle = friends.friendsOf(subject);
        circle.stream().filter(push::isConnected).forEach(viewers::add);
      }
      if (only != null) {
        viewers.retainAll(only);
      }
      var seenRevisions = revisionsOf(viewers);
      var hidden = settings.hidden(viewers);
      stale = false;
      for (var viewer : viewers) {
        boolean visibleTo = online && shown && circle.contains(viewer) && !hidden.contains(viewer);
        stale =
            !locked(
                viewer,
                () -> {
                  if (revision(subject) != revision
                      || revision(viewer) != seenRevisions.get(viewer)
                      || presence.isOnline(subject) != online) {
                    return false;
                  }
                  if (!visibleTo) {
                    retractLocked(viewer, subject);
                  } else if (!blind.contains(viewer) && push.isConnected(viewer)) {
                    presence.see(viewer, subject);
                    push.send(viewer, changed(subject, true));
                  }
                  return true;
                });
        if (stale) {
          break;
        }
      }
    }
  }

  /**
   * Gửi toàn bộ trạng thái cho một tab, hoặc mọi tab khi {@code channelId} null. {@code retry} thì
   * không gửi lại "không biết".
   */
  private void snapshot(UserId viewer, String channelId, boolean retry) {
    boolean done = false;
    // Đã đóng hết tab thì không hỏi user-service nữa.
    while (!done && push.isConnected(viewer)) {
      if (!known()) {
        unknown(viewer, channelId);
        return;
      }
      long revision = revision(viewer);
      Set<UserId> circle;
      try {
        circle = settings.visible(viewer) ? friends.friendsOf(viewer) : Set.of();
      } catch (DirectoryUnavailableException e) {
        pending.add(viewer);
        if (!retry) {
          unknown(viewer, channelId);
        }
        return;
      }
      var seenRevisions = revisionsOf(circle);
      var hidden = settings.hidden(circle);
      done =
          locked(
              viewer,
              () -> {
                if (revision(viewer) != revision
                    || circle.stream().anyMatch(it -> revision(it) != seenRevisions.get(it))) {
                  return false;
                }
                if (!push.isConnected(viewer)) {
                  return true;
                }
                var online =
                    circle.stream()
                        .filter(it -> !hidden.contains(it) && presence.isOnline(it))
                        .collect(Collectors.toSet());
                if (channelId == null) {
                  presence.seeOnly(viewer, online);
                } else {
                  online.forEach(it -> presence.see(viewer, it));
                }
                blind.remove(viewer);
                send(
                    viewer,
                    channelId,
                    message(
                        SNAPSHOT,
                        new PresenceSnapshot(
                            true, online.stream().map(UserId::value).toList())));
                return true;
              });
    }
  }

  private void unknown(UserId viewer, String channelId) {
    locked(
        viewer,
        () -> {
          if (push.isConnected(viewer)) {
            blind.add(viewer);
            send(viewer, channelId, message(SNAPSHOT, new PresenceSnapshot(false, List.of())));
          }
          return true;
        });
  }

  private void retract(UserId viewer, UserId subject) {
    locked(
        viewer,
        () -> {
          retractLocked(viewer, subject);
          return true;
        });
  }

  /** Chỉ ai từng được báo là online mới nhận tin offline, nên người lạ không nhận gì. */
  private void retractLocked(UserId viewer, UserId subject) {
    if (presence.unsee(viewer, subject)) {
      push.send(viewer, changed(subject, false));
    }
  }

  private void send(UserId viewer, String channelId, PushMessage message) {
    if (channelId == null) {
      push.send(viewer, message);
    } else {
      push.send(viewer, channelId, message);
    }
  }

  private PushMessage changed(UserId subject, boolean online) {
    return message(CHANGED, new PresenceChange(subject.value(), online));
  }

  private PushMessage message(String type, Object data) {
    return new PushMessage(UUID.randomUUID().toString(), type, clock.instant(), data);
  }

  private boolean known() {
    return !clock.instant().isBefore(startedAt.plus(STARTUP));
  }

  private void revise(UserId user) {
    revisions.merge(user, 1L, Long::sum);
  }

  private long revision(UserId user) {
    return revisions.getOrDefault(user, 0L);
  }

  private Map<UserId, Long> revisionsOf(Set<UserId> users) {
    return users.stream().collect(Collectors.toMap(Function.identity(), this::revision));
  }

  private boolean locked(UserId viewer, BooleanSupplier work) {
    var lock = locks[Math.floorMod(viewer.hashCode(), locks.length)];
    lock.lock();
    try {
      return work.getAsBoolean();
    } finally {
      lock.unlock();
    }
  }

  /** Trạng thái online hỏng không được làm event phải thử lại hay làm hỏng chuông. */
  private void guard(UserId user, Runnable work) {
    try {
      work.run();
    } catch (RuntimeException e) {
      pending.add(user);
      LOG.log(System.Logger.Level.WARNING, "Không đẩy được trạng thái online: {0}", e.getMessage());
    }
  }
}
