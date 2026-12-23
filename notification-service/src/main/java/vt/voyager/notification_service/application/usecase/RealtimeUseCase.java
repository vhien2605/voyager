package vt.voyager.notification_service.application.usecase;

import vt.voyager.notification_service.application.dto.IssuedTicket;
import vt.voyager.notification_service.application.port.inbound.RealtimePort;
import vt.voyager.notification_service.domain.exception.RevocationUnavailableException;
import vt.voyager.notification_service.domain.port.ClientChannel;
import vt.voyager.notification_service.domain.port.PushPort;
import vt.voyager.notification_service.domain.port.TicketPort;
import vt.voyager.notification_service.domain.port.TokenRevocationPort;
import vt.voyager.notification_service.domain.value.CloseReason;
import vt.voyager.notification_service.domain.value.ConnectionRef;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.PushMessage;
import vt.voyager.notification_service.domain.value.UserId;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class RealtimeUseCase implements RealtimePort {
  private static final Duration TICKET_TTL = Duration.ofSeconds(30);
  private static final Duration MAX_UNCHECKED = Duration.ofSeconds(5);

  private final TicketPort tickets;
  private final TokenRevocationPort revocations;
  private final PushPort push;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  /** Lần cuối kiểm được thu hồi cho mọi kết nối. */
  private volatile Instant checkedAt;

  public RealtimeUseCase(
      TicketPort tickets, TokenRevocationPort revocations, PushPort push, Clock clock) {
    this.tickets = tickets;
    this.revocations = revocations;
    this.push = push;
    this.clock = clock;
    this.checkedAt = clock.instant();
  }

  @Override
  public IssuedTicket issueTicket(LoginSession session) {
    var bytes = new byte[32];
    random.nextBytes(bytes);
    String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    tickets.save(ticket, session, TICKET_TTL);
    return new IssuedTicket(ticket, clock.instant().plus(TICKET_TTL));
  }

  @Override
  public Optional<LoginSession> redeem(String ticket) {
    return tickets
        .take(ticket)
        .filter(session -> revocations.revoked(List.of(session)).isEmpty());
  }

  @Override
  public boolean connect(LoginSession session, ClientChannel channel) {
    boolean added = push.add(session, channel);
    if (!added) {
      channel.close(CloseReason.TOO_MANY);
    }
    return added;
  }

  @Override
  public void disconnect(UserId user, String channelId) {
    push.remove(user, channelId);
  }

  @Override
  public boolean isConnected(UserId user) {
    return push.isConnected(user);
  }

  @Override
  public void send(UserId user, String type, Object data) {
    push.send(user, new PushMessage(UUID.randomUUID().toString(), type, clock.instant(), data));
  }

  @Override
  public Set<UserId> closeRevoked() {
    var closed = new HashSet<UserId>();
    var connections = push.connections();
    if (connections.isEmpty()) {
      checkedAt = clock.instant();
      return closed;
    }
    try {
      var revoked = revocations.revoked(connections.stream().map(ConnectionRef::session).toList());
      checkedAt = clock.instant();
      connections.stream()
          .filter(it -> revoked.contains(it.session()))
          .forEach(
              it -> {
                push.close(it, CloseReason.REVOKED);
                closed.add(it.session().userId());
              });
    } catch (RevocationUnavailableException e) {
      if (Duration.between(checkedAt, clock.instant()).compareTo(MAX_UNCHECKED) > 0) {
        connections.forEach(it -> push.close(it, CloseReason.UNVERIFIABLE));
      }
    }
    return closed;
  }

  @Override
  public void ping() {
    push.connections().stream()
        .filter(it -> !push.ping(it))
        .forEach(it -> push.close(it, CloseReason.UNRESPONSIVE));
  }
}
