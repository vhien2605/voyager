package vt.voyager.user_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.adapter.inbound.facade.ActivityFacade;

@Slf4j
@Component
@RequiredArgsConstructor
public class ActivitySyncJob {
  private final ActivityFacade facade;

  @Scheduled(
      initialDelayString = "${voyager.keycloak.poll-interval}",
      fixedDelayString = "${voyager.keycloak.poll-interval}")
  public void run() {
    try {
      facade.recordAccountEvents();
    } catch (RuntimeException e) {
      log.warn("Chưa đọc được sự kiện tài khoản từ Keycloak: {}", e.getMessage());
    }
  }
}
