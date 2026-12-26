package vt.voyager.community_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.facade.PostWriteFacade;
import vt.voyager.community_service.adapter.inbound.facade.PublishingFacade;

/** Mỗi giờ một lần, cùng giờ với việc dọn file. */
@Component
@RequiredArgsConstructor
public class PostCleanupJob {
  private final PostWriteFacade posts;
  private final PublishingFacade publishing;

  @Scheduled(cron = "${voyager.cleanup.cron}")
  public void run() {
    posts.removeOldSends();
    publishing.cleanUp();
  }
}
