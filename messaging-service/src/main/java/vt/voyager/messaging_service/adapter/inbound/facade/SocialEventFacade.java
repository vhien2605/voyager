package vt.voyager.messaging_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.messaging_service.application.port.inbound.SocialEventPort;

@Component
@RequiredArgsConstructor
public class SocialEventFacade {
  private final SocialEventPort events;

  public void relationshipEnded(UUID one, UUID other) {
    events.relationshipEnded(one, other);
  }
}
