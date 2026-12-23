package vt.voyager.notification_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.notification_service.adapter.inbound.facade.NotificationFacade;

/** Mỗi ngày một lần; lỗi giữa chừng thì lần sau xoá tiếp. */
@Component
@RequiredArgsConstructor
public class CleanupJob {
  private final NotificationFacade notifications;

  @Scheduled(cron = "${voyager.cleanup.cron}")
  public void run() {
    notifications.purge();
  }
}
