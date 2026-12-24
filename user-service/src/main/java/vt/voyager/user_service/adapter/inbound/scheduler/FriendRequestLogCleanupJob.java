package vt.voyager.user_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.adapter.inbound.facade.InternalSocialFacade;

/** Mỗi ngày một lần; lỗi giữa chừng thì lần sau xoá tiếp. */
@Component
@RequiredArgsConstructor
public class FriendRequestLogCleanupJob {
  private final InternalSocialFacade social;

  @Scheduled(cron = "${voyager.cleanup.cron}")
  public void run() {
    social.purgeInvitationLog();
  }
}
