package vt.voyager.recommend_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSyncFacade;

/** Xoá hẳn chữ đã thu hồi khỏi file của Elasticsearch (hạn 24 giờ). */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurgeJob {
  private final MessageSyncFacade messages;

  @Scheduled(fixedDelayString = "${voyager.purge.interval}")
  void run() {
    try {
      long left = messages.purgeDeleted();
      if (left > 0) {
        log.warn("Còn {} bản đã xoá trong file sau lượt dọn", left);
      }
    } catch (RuntimeException e) {
      log.warn("Chưa dọn được: {}", e.getClass().getSimpleName());
    }
  }
}
