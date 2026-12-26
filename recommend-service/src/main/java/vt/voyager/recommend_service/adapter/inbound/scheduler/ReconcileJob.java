package vt.voyager.recommend_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSyncFacade;

/** Chạy ngay khi khởi động; mỗi nhịp chỉ làm khi tới hạn, nên lượt hỏng được thử lại sớm. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReconcileJob {
  private final MessageSyncFacade messages;

  @Scheduled(fixedDelayString = "${voyager.reconcile.tick}")
  void run() {
    long started = System.nanoTime();
    try {
      int copied = messages.reconcile();
      if (copied > 0) {
        log.info("Đối chiếu xong {} tin trong {} ms", copied, millisSince(started));
      }
    } catch (RuntimeException e) {
      log.warn("Đối chiếu chưa xong: {}", e.getClass().getSimpleName());
    }
  }

  private static long millisSince(long started) {
    return (System.nanoTime() - started) / 1_000_000;
  }
}
