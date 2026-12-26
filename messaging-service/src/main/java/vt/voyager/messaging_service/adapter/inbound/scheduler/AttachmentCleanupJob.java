package vt.voyager.messaging_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.messaging_service.adapter.inbound.facade.AttachmentFacade;

/** Mỗi giờ một lần; lỗi giữa chừng thì lần sau làm tiếp. */
@Component
@RequiredArgsConstructor
public class AttachmentCleanupJob {
  private final AttachmentFacade attachments;

  @Scheduled(cron = "${voyager.cleanup.cron}")
  public void run() {
    attachments.cleanUp();
  }
}
