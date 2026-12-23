package vt.voyager.notification_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.notification_service.application.dto.SocialEventCommand;
import vt.voyager.notification_service.application.dto.SocialEventCommand.Type;
import vt.voyager.notification_service.application.port.inbound.SocialEventPort;

/** Mỗi event một giao dịch: ghi inbox và thay đổi chuông cùng lúc. */
@Component
@RequiredArgsConstructor
public class SocialEventFacade {
  private final SocialEventPort events;

  @Transactional
  public void requested(UUID event, Instant at, UUID request, UUID from, UUID to) {
    events.handle(new SocialEventCommand(event, Type.REQUESTED, at, from, to, request));
  }

  @Transactional
  public void requestClosed(UUID event, Instant at, UUID request, UUID from, UUID to) {
    events.handle(new SocialEventCommand(event, Type.CLOSED, at, from, to, request));
  }

  @Transactional
  public void accepted(UUID event, Instant at, UUID request, UUID from, UUID to) {
    events.handle(new SocialEventCommand(event, Type.ACCEPTED, at, from, to, request));
  }

  @Transactional
  public void removed(UUID event, Instant at, UUID one, UUID other) {
    events.handle(new SocialEventCommand(event, Type.REMOVED, at, one, other, null));
  }

  @Transactional
  public void followed(UUID event, Instant at, UUID follower, UUID followee) {
    events.handle(new SocialEventCommand(event, Type.FOLLOWED, at, follower, followee, null));
  }

  @Transactional
  public void blocked(UUID event, Instant at, UUID blocker, UUID blocked) {
    events.handle(new SocialEventCommand(event, Type.BLOCKED, at, blocker, blocked, null));
  }
}
