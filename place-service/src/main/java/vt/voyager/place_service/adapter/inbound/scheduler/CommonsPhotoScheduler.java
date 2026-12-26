package vt.voyager.place_service.adapter.inbound.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;

/**
 * Chạy CommonsPhotoResolver trên {@code ingestTaskScheduler} (ADR-019, ADR-023). Use case tự giữ
 * khoảng cách 2 giây giữa hai lô; tắt bằng {@code voyager.ingest.enabled=false} hoặc {@code
 * voyager.commons.enabled=false}.
 */
@Component
@ConditionalOnProperty(
    name = {"voyager.ingest.enabled", "voyager.commons.enabled"},
    havingValue = "true",
    matchIfMissing = true)
public class CommonsPhotoScheduler {
  private final IngestFacade facade;

  public CommonsPhotoScheduler(IngestFacade facade) {
    this.facade = facade;
  }

  @Scheduled(
      initialDelayString = "${voyager.commons.poll-interval:5s}",
      fixedDelayString = "${voyager.commons.poll-interval:5s}",
      scheduler = "ingestTaskScheduler")
  public void run() {
    facade.resolvePhotosOnce();
  }
}
