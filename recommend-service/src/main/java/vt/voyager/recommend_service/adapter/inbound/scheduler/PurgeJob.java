package vt.voyager.recommend_service.adapter.inbound.scheduler;

import java.util.function.LongSupplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSyncFacade;
import vt.voyager.recommend_service.adapter.inbound.facade.PostSyncFacade;

/** Xoá hẳn chữ đã thu hồi và các từ của bài đã xoá khỏi file của Elasticsearch (hạn 24 giờ). */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurgeJob {
  private final MessageSyncFacade messages;
  private final PostSyncFacade posts;

  @Scheduled(fixedDelayString = "${voyager.purge.interval}")
  void run() {
    purge(messages::purgeDeleted);
    purge(posts::purgeDeleted);
  }

  private void purge(LongSupplier deleted) {
    try {
      long left = deleted.getAsLong();
      if (left > 0) {
        log.warn("Còn {} bản đã xoá trong file sau lượt dọn", left);
      }
    } catch (RuntimeException e) {
      log.warn("Chưa dọn được: {}", e.getClass().getSimpleName());
    }
  }
}
