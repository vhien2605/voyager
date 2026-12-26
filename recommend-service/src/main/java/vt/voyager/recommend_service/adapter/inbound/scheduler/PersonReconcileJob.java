package vt.voyager.recommend_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.facade.PersonSyncFacade;

/** Chạy ngay khi khởi động; mỗi nhịp đọc lại toàn bộ chỉ khi tới hạn. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonReconcileJob {
  private final PersonSyncFacade people;

  @Scheduled(fixedDelayString = "${voyager.people.tick}")
  void run() {
    long started = System.nanoTime();
    try {
      int copied = people.reconcile();
      if (copied > 0) {
        log.info(
            "Đọc lại xong {} người trong {} ms",
            copied,
            (System.nanoTime() - started) / 1_000_000);
      }
    } catch (RuntimeException e) {
      log.warn("Đọc lại người chưa xong: {}", e.getClass().getSimpleName());
    }
  }
}
