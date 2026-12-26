package vt.voyager.place_service.adapter.inbound.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.PhotoImportFacade;

/**
 * Chạy job nhập ảnh lúc khởi động rồi theo lịch (FR-009). Tắt bằng
 * {@code voyager.photos.import.enabled=false} (e2e và test).
 */
@Component
@ConditionalOnProperty(name = "voyager.photos.import.enabled", havingValue = "true", matchIfMissing = true)
public class PhotoImportScheduler {
  static final int BATCH = 20;
  private static final Logger log = LoggerFactory.getLogger(PhotoImportScheduler.class);

  private final PhotoImportFacade facade;

  public PhotoImportScheduler(PhotoImportFacade facade) {
    this.facade = facade;
  }

  @Scheduled(initialDelay = 0, fixedDelayString = "${voyager.photos.import.interval:10m}")
  public void run() {
    int processed = facade.runOnce(BATCH);
    if (processed > 0) {
      log.info("Đã xử lý {} ảnh", processed);
    }
  }
}
