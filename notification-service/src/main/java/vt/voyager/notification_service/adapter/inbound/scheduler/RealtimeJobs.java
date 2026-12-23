package vt.voyager.notification_service.adapter.inbound.scheduler;

import vt.voyager.notification_service.adapter.inbound.facade.RealtimeFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RealtimeJobs {
  private final RealtimeFacade realtime;

  /** Kết nối sống lâu không đi qua filter nên phải tự tra thu hồi. */
  @Scheduled(fixedRateString = "3s")
  public void closeRevoked() {
    realtime.closeRevoked();
  }

  @Scheduled(fixedRateString = "${voyager.realtime.ping-interval}")
  public void ping() {
    realtime.ping();
  }
}
