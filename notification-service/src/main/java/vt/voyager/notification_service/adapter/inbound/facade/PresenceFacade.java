package vt.voyager.notification_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.notification_service.application.port.inbound.PresencePort;

/** Không mở giao dịch: chỉ có một câu lệnh ghi. */
@Component
@RequiredArgsConstructor
public class PresenceFacade {
  private final PresencePort presence;

  public boolean visible(UUID me) {
    return presence.visible(me);
  }

  public void changeVisibility(UUID me, boolean visible) {
    presence.changeVisibility(me, visible);
  }

  public void tick() {
    presence.tick();
  }
}
