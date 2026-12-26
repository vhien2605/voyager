package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.application.port.inbound.SocialEventPort;

@Component
@RequiredArgsConstructor
public class SocialEventFacade {
  private final SocialEventPort events;

  public void relationshipBegan(UUID one, UUID other) {
    events.relationshipBegan(one, other);
  }

  public void relationshipEnded(UUID one, UUID other) {
    events.relationshipEnded(one, other);
  }
}
