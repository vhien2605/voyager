package vt.voyager.notification_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.notification_service.application.dto.SocialEventCommand;
import vt.voyager.notification_service.application.dto.SocialEventCommand.Type;
import vt.voyager.notification_service.application.port.inbound.PresencePort;
import vt.voyager.notification_service.application.port.inbound.SocialEventPort;
import vt.voyager.notification_service.domain.value.UserId;

/** Mỗi event một giao dịch: ghi inbox và thay đổi chuông cùng lúc. */
@Component
@RequiredArgsConstructor
public class SocialEventFacade {
  private final SocialEventPort events;
  private final TransactionTemplate transactions;
  private final RealtimeFacade realtime;
  private final PresencePort presence;

  public void requested(UUID event, Instant at, UUID request, UUID from, UUID to) {
    apply(new SocialEventCommand(event, Type.REQUESTED, at, from, to, request));
  }

  public void requestClosed(UUID event, Instant at, UUID request, UUID from, UUID to) {
    apply(new SocialEventCommand(event, Type.CLOSED, at, from, to, request));
  }

  public void accepted(UUID event, Instant at, UUID request, UUID from, UUID to) {
    apply(new SocialEventCommand(event, Type.ACCEPTED, at, from, to, request));
  }

  public void removed(UUID event, Instant at, UUID one, UUID other) {
    apply(new SocialEventCommand(event, Type.REMOVED, at, one, other, null));
  }

  public void followed(UUID event, Instant at, UUID follower, UUID followee) {
    apply(new SocialEventCommand(event, Type.FOLLOWED, at, follower, followee, null));
  }

  public void blocked(UUID event, Instant at, UUID blocker, UUID blocked) {
    apply(new SocialEventCommand(event, Type.BLOCKED, at, blocker, blocked, null));
  }

  /**
   * Chỉ đẩy tin sau khi giao dịch đã commit. Trạng thái online xét lại cả khi chuông không đổi và
   * khi event lặp.
   */
  private void apply(SocialEventCommand command) {
    var changes = transactions.execute(status -> events.handle(command));
    var from = new UserId(command.from());
    var to = new UserId(command.to());
    switch (command.type()) {
      case ACCEPTED -> presence.relationshipChanged(from, to, false);
      case REMOVED, BLOCKED -> presence.relationshipChanged(from, to, true);
      default -> {
        // Lời mời và theo dõi không đổi ai thấy ai online.
      }
    }
    realtime.announce(changes);
  }
}
